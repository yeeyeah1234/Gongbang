package com.gongbang.admin.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.auth.dto.LoginRequest;
import com.gongbang.auth.service.AuthService;
import com.gongbang.auth.service.EmailVerificationService;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.repository.MemberRepository;
import com.gongbang.notification.service.EmailDispatcher;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=",
            "spring.datasource.url=${TEST_DATASOURCE_URL:}",
            "spring.datasource.username=${TEST_DATASOURCE_USERNAME:root}",
            "spring.datasource.password=${TEST_DATASOURCE_PASSWORD:}",
            "app.profile-storage=local"
        })
@EnabledIfEnvironmentVariable(named = "TEST_DATASOURCE_URL", matches = ".*_test.*")
class AdminLoginUnlockMysqlTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminLoginUnlockService votes;
    @Autowired AuthService auth;
    @Autowired PasswordEncoder encoder;
    @Autowired MemberRepository members;
    @Autowired PlatformTransactionManager tm;
    @MockBean EmailDispatcher dispatcher;
    @MockBean EmailVerificationService verification;
    final List<Long> ids = new ArrayList<>();
    Long target;
    String email;

    @BeforeEach
    void setup() {
        for (int i = 0; i < 5; i++) ids.add(member(true));
        target = ids.get(0);
        email = jdbc.queryForObject("SELECT email FROM member WHERE id=?", String.class, target);
    }

    Long member(boolean senior) {
        String e = UUID.randomUUID() + "@test.local";
        jdbc.update(
                "INSERT INTO member(email,nickname,password_hash,status,role,login_type,senior_admin) VALUES (?,?,?,'ACTIVE','ADMIN','EMAIL',?)",
                e,
                "v" + UUID.randomUUID().toString().substring(0, 8),
                encoder.encode("correctPass1!"),
                senior);
        return jdbc.queryForObject("SELECT id FROM member WHERE email=?", Long.class, e);
    }

    @AfterEach
    void cleanup() {
        for (Long id : ids) {
            jdbc.update(
                    "DELETE v FROM admin_login_unlock_vote v JOIN admin_login_unlock r ON r.id=v.request_id WHERE r.target_id=?",
                    id);
            jdbc.update("DELETE FROM admin_login_unlock WHERE target_id=?", id);
            jdbc.update(
                    "DELETE FROM admin_activity WHERE actor_id=? OR (target_type='MEMBER' AND target_id=?)",
                    id,
                    id);
            jdbc.update("DELETE FROM email_outbox WHERE receiver_id=?", id);
            jdbc.update("DELETE FROM notification WHERE receiver_id=? OR actor_id=?", id, id);
            jdbc.update("DELETE FROM refresh_token WHERE member_id=?", id);
            jdbc.update("DELETE FROM member WHERE id=?", id);
        }
    }

    Long request() {
        jdbc.update("UPDATE member SET login_fail_count=5 WHERE id=?", target);
        new TransactionTemplate(tm)
                .executeWithoutResult(
                        s -> votes.request(members.findForRoleUpdate(target).orElseThrow()));
        return jdbc.queryForObject(
                "SELECT MAX(id) FROM admin_login_unlock WHERE target_id=?", Long.class, target);
    }

    int failures() {
        return jdbc.queryForObject(
                "SELECT login_fail_count FROM member WHERE id=?", Integer.class, target);
    }

    @Test
    void voteSeesApprovalCommittedAfterItsInitialPermissionRead() {
        Long id = request();
        var pool = Executors.newSingleThreadExecutor();
        try {
            var result =
                    new TransactionTemplate(tm)
                            .execute(
                                    status -> {
                                        jdbc.queryForObject(
                                                "SELECT role FROM member WHERE id=?",
                                                String.class,
                                                ids.get(2));
                                        try {
                                            pool.submit(() -> votes.vote(ids.get(1), id, true))
                                                    .get(10, TimeUnit.SECONDS);
                                        } catch (Exception e) {
                                            throw new RuntimeException(e);
                                        }
                                        return votes.vote(ids.get(2), id, true);
                                    });
            assertThat(result.approvals()).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void fifthFailureCreatesOneRequestAndOneNotificationPerOtherSenior() {
        jdbc.update("UPDATE member SET login_fail_count=4 WHERE id=?", target);
        for (int i = 0; i < 2; i++)
            assertThatThrownBy(
                            () ->
                                    auth.login(
                                            new LoginRequest(email, "wrong", false, null),
                                            UUID.randomUUID().toString()))
                    .isInstanceOf(BusinessException.class);
        assertThat(failures()).isEqualTo(5);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_login_unlock WHERE target_id=?",
                                Integer.class,
                                target))
                .isEqualTo(1);
        for (Long voter : ids.subList(1, 5))
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM notification WHERE receiver_id=? AND type='ADMIN_LOGIN_UNLOCK'",
                                    Integer.class,
                                    voter))
                    .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM notification WHERE receiver_id=? AND type='ADMIN_LOGIN_UNLOCK'",
                                Integer.class,
                                target))
                .isZero();
    }

    @Test
    void majorityIsThreeAndConcurrentLastVotesExecuteOnce() throws Exception {
        Long r = request();
        votes.vote(ids.get(1), r, true);
        votes.vote(ids.get(1), r, true);
        assertThat(votes.vote(ids.get(2), r, true).approvals()).isEqualTo(2);
        assertThat(failures()).isEqualTo(5);
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a =
                    pool.submit(
                            () -> {
                                start.await();
                                return votes.vote(ids.get(3), r, true);
                            });
            var b =
                    pool.submit(
                            () -> {
                                start.await();
                                return votes.vote(ids.get(4), r, true);
                            });
            start.countDown();
            assertThat(a.get(15, TimeUnit.SECONDS).status()).isEqualTo("APPROVED");
            assertThat(b.get(15, TimeUnit.SECONDS).status()).isEqualTo("APPROVED");
        } finally {
            pool.shutdownNow();
        }
        assertThat(failures()).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_activity WHERE action='LOGIN_UNLOCK_APPROVED' AND target_id=?",
                                Integer.class,
                                target))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_activity WHERE target_id=? AND senior_only=false",
                                Integer.class,
                                target))
                .isZero();
    }

    @Test
    void selfAndGeneralAdminCannotVoteOrReadAndVotesCannotBeChanged() {
        Long r = request(), general = member(false);
        ids.add(general);
        assertThatThrownBy(() -> votes.list(general, 0)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> votes.get(general, r)).isInstanceOf(BusinessException.class);
        assertThat(votes.get(ids.get(1), r).id()).isEqualTo(r);
        assertThatThrownBy(() -> votes.vote(general, r, true))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> votes.vote(target, r, true)).isInstanceOf(BusinessException.class);
        votes.vote(ids.get(1), r, false);
        assertThatThrownBy(() -> votes.vote(ids.get(1), r, true))
                .isInstanceOf(BusinessException.class);
        assertThat(votes.vote(ids.get(2), r, false).status()).isEqualTo("REJECTED");
        assertThat(votes.vote(ids.get(3), r, true).status()).isEqualTo("REJECTED");
        assertThat(failures()).isEqualTo(5);
    }

    @Test
    void oldCycleVotesCannotUnlockNewFailures() {
        Long old = request();
        votes.vote(ids.get(1), old, true);
        votes.vote(ids.get(2), old, true);
        new TransactionTemplate(tm)
                .executeWithoutResult(
                        s -> members.findForRoleUpdate(target).orElseThrow().resetLoginFail());
        Long fresh = request();
        assertThat(fresh).isNotEqualTo(old);
        assertThat(votes.vote(ids.get(3), old, true).status()).isEqualTo("RESOLVED");
        assertThat(failures()).isEqualTo(5);
    }

    @Test
    void expiredRequestAndFormerSeniorCannotApprove() {
        Long r = request();
        jdbc.update("UPDATE member SET senior_admin=false WHERE id=?", ids.get(1));
        assertThatThrownBy(() -> votes.vote(ids.get(1), r, true))
                .isInstanceOf(BusinessException.class);
        jdbc.update(
                "UPDATE admin_login_unlock SET expires_at=? WHERE id=?",
                LocalDateTime.now().minusDays(1),
                r);
        assertThat(votes.vote(ids.get(2), r, true).status()).isEqualTo("EXPIRED");
        assertThat(failures()).isEqualTo(5);
    }

    @Test
    void verifiedSeniorCanRecoverDirectlyWithoutVotesEvenFromTimeLock() {
        Long r = request();
        votes.vote(ids.get(1), r, false);
        votes.vote(ids.get(2), r, false);
        jdbc.update(
                "UPDATE member SET login_fail_count=10,locked_until=? WHERE id=?",
                LocalDateTime.now().plusMinutes(30),
                target);
        when(verification.requireVerifiedEmail(eq("verified"), any(), eq(email))).thenReturn(email);
        auth.login(
                new LoginRequest(email, "correctPass1!", false, "verified"),
                UUID.randomUUID().toString());
        assertThat(failures()).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT locked_until FROM member WHERE id=?",
                                LocalDateTime.class,
                                target))
                .isNull();
    }
}
