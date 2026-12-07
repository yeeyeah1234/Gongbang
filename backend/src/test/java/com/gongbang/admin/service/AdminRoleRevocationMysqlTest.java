package com.gongbang.admin.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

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
class AdminRoleRevocationMysqlTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminRoleRevocationService votes;
    @Autowired AuthService auth;
    @Autowired PasswordEncoder encoder;
    @Autowired MemberRepository members;
    @Autowired PlatformTransactionManager tm;
    @MockBean EmailDispatcher dispatcher;
    @MockBean EmailVerificationService verification;
    @MockBean AdminRoleVoteExpiryScheduler expiryScheduler;
    @Autowired com.gongbang.admin.repository.AdminRoleRevocationRepository requests;
    final List<Long> ids = new ArrayList<>();
    Long target;
    String email;

    @BeforeEach
    void setup() {
        for (int i = 0; i < 5; i++) ids.add(member(true));
        target = member(false);
        ids.add(target);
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
                    "DELETE v FROM admin_role_revocation_vote v JOIN admin_role_revocation r ON r.id=v.request_id WHERE r.target_id=?",
                    id);
            jdbc.update("DELETE FROM admin_role_revocation WHERE target_id=?", id);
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
        return votes.request(ids.get(0), target, "권한 회수 검토").id();
    }

    String role() {
        return jdbc.queryForObject("SELECT role FROM member WHERE id=?", String.class, target);
    }

    void assertResults(Long requestId, String messagePart, boolean notifyTarget) {
        for (Long receiver : ids) {
            int expected = receiver.equals(target) && !notifyTarget ? 0 : 1;
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM notification WHERE receiver_id=? AND target_id=? AND type='ADMIN_ROLE_VOTE_RESULT'",
                                    Integer.class,
                                    receiver,
                                    requestId))
                    .isEqualTo(expected);
            if (expected == 0) continue;
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT message FROM notification WHERE receiver_id=? AND target_id=? AND type='ADMIN_ROLE_VOTE_RESULT'",
                                    String.class,
                                    receiver,
                                    requestId))
                    .contains(messagePart);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT link_url FROM notification WHERE receiver_id=? AND target_id=? AND type='ADMIN_ROLE_VOTE_RESULT'",
                                    String.class,
                                    receiver,
                                    requestId))
                    .isEqualTo(
                            receiver.equals(target)
                                    ? "/mypage/profile"
                                    : "/admin/role-revocation-votes?requestId=" + requestId);
        }
    }

    @Test
    void requestIsIdempotentAndNotifiesFiveSeniors() {
        Long id = request();
        assertThat(request()).isEqualTo(id);
        assertThat(role()).isEqualTo("ADMIN");
        for (Long voter : ids.subList(0, 5))
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM notification WHERE receiver_id=? AND type='ADMIN_ROLE_VOTE'",
                                    Integer.class,
                                    voter))
                    .isEqualTo(1);
    }

    @Test
    void threeVotesIncludingRequesterRevokeOnceConcurrently() throws Exception {
        Long id = request();
        votes.vote(ids.get(0), id, true);
        votes.vote(ids.get(0), id, true);
        votes.vote(ids.get(1), id, true);
        assertThat(role()).isEqualTo("ADMIN");
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a =
                    pool.submit(
                            () -> {
                                start.await();
                                return votes.vote(ids.get(2), id, true);
                            });
            var b =
                    pool.submit(
                            () -> {
                                start.await();
                                return votes.vote(ids.get(3), id, true);
                            });
            start.countDown();
            assertThat(a.get(10, TimeUnit.SECONDS).status()).isEqualTo("APPROVED");
            assertThat(b.get(10, TimeUnit.SECONDS).status()).isEqualTo("APPROVED");
        } finally {
            pool.shutdownNow();
        }
        assertThat(role()).isEqualTo("USER");
        votes.completeExpired(id);
        assertResults(id, "승인되어", true);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_activity WHERE target_id=? AND action='ADMIN_REVOKED'",
                                Integer.class,
                                target))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_activity WHERE target_id=? AND senior_only=0",
                                Integer.class,
                                target))
                .isZero();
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
                                        // 권한 조회로 스냅샷을 만든 뒤 다른 요청이 먼저 표를 제출한 상황.
                                        jdbc.queryForObject(
                                                "SELECT role FROM member WHERE id=?",
                                                String.class,
                                                ids.get(1));
                                        try {
                                            pool.submit(() -> votes.vote(ids.get(0), id, true))
                                                    .get(10, TimeUnit.SECONDS);
                                        } catch (Exception e) {
                                            throw new RuntimeException(e);
                                        }
                                        return votes.vote(ids.get(1), id, true);
                                    });
            assertThat(result.approvals()).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void requestSeesRequestCommittedAfterItsInitialPermissionRead() {
        var pool = Executors.newSingleThreadExecutor();
        try {
            new TransactionTemplate(tm)
                    .executeWithoutResult(
                            status -> {
                                jdbc.queryForObject(
                                        "SELECT role FROM member WHERE id=?",
                                        String.class,
                                        ids.get(1));
                                try {
                                    Long first =
                                            pool.submit(this::request).get(10, TimeUnit.SECONDS);
                                    assertThat(votes.request(ids.get(1), target, "중복 요청").id())
                                            .isEqualTo(first);
                                } catch (Exception e) {
                                    throw new RuntimeException(e);
                                }
                            });
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM admin_role_revocation WHERE target_id=?",
                                    Integer.class,
                                    target))
                    .isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void generalAdminsCannotRequestReadOrVoteAndSeniorsCannotBeTargets() {
        assertThatThrownBy(() -> votes.request(target, ids.get(0), "test"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> votes.request(ids.get(0), ids.get(1), "test"))
                .isInstanceOf(BusinessException.class);
        Long id = request();
        assertThatThrownBy(() -> votes.list(target, 0)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> votes.get(target, id)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> votes.vote(target, id, true))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void rejectedAndExpiredRequestsDoNotRevokeAndMayBeRequestedAgain() {
        Long id = request();
        votes.vote(ids.get(0), id, false);
        assertThatThrownBy(() -> votes.vote(ids.get(0), id, true))
                .isInstanceOf(BusinessException.class);
        votes.vote(ids.get(1), id, false);
        assertThat(votes.vote(ids.get(2), id, false).status()).isEqualTo("REJECTED");
        votes.vote(ids.get(3), id, false);
        assertResults(id, "부결되어", true);
        Long next = request();
        assertThat(next).isNotEqualTo(id);
        jdbc.update(
                "UPDATE admin_role_revocation SET expires_at=NOW()-INTERVAL 1 HOUR WHERE id=?",
                next);
        assertThat(votes.vote(ids.get(0), next, true).status()).isEqualTo("EXPIRED");
        assertResults(next, "만료되어", true);
        assertThat(role()).isEqualTo("ADMIN");
    }

    @Test
    void oldVotesCannotRevokeReappointedAdmin() {
        Long id = request();
        votes.vote(ids.get(0), id, true);
        votes.vote(ids.get(1), id, true);
        new TransactionTemplate(tm)
                .executeWithoutResult(
                        s -> {
                            var m = members.findForRoleUpdate(target).orElseThrow();
                            m.revokeAdmin();
                            m.grantAdmin();
                        });
        assertThat(votes.vote(ids.get(2), id, true).status()).isEqualTo("RESOLVED");
        assertResults(id, "상태가 바뀌어", false);
        assertThat(role()).isEqualTo("ADMIN");
    }

    @Test
    void withdrawnVoterCannotSupplyThirdApproval() {
        Long id = request();
        votes.vote(ids.get(0), id, true);
        votes.vote(ids.get(1), id, true);
        jdbc.update("UPDATE member SET senior_admin=0 WHERE id=?", ids.get(1));
        assertThat(votes.vote(ids.get(2), id, true).approvals()).isEqualTo(2);
        assertThat(role()).isEqualTo("ADMIN");
        assertThatThrownBy(() -> votes.vote(ids.get(1), id, true))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void schedulerNotifiesExpiredVotesOnceWithoutAnyoneOpeningThePage() {
        Long id = request();
        jdbc.update(
                "UPDATE admin_role_revocation SET expires_at=NOW()-INTERVAL 1 HOUR WHERE id=?", id);
        var scheduler = new AdminRoleVoteExpiryScheduler(requests, votes);
        scheduler.expire();
        scheduler.expire();
        assertResults(id, "만료되어", true);
        assertThat(role()).isEqualTo("ADMIN");
    }

    @Test
    void rollbackDoesNotKeepResultNotificationsOrRoleChange() {
        Long id = request();
        votes.vote(ids.get(0), id, true);
        votes.vote(ids.get(1), id, true);
        new TransactionTemplate(tm)
                .executeWithoutResult(
                        tx -> {
                            votes.vote(ids.get(2), id, true);
                            tx.setRollbackOnly();
                        });
        assertThat(role()).isEqualTo("ADMIN");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM notification WHERE target_id=? AND type='ADMIN_ROLE_VOTE_RESULT'",
                                Integer.class,
                                id))
                .isZero();
        votes.vote(ids.get(2), id, true);
        assertResults(id, "승인되어", true);
    }
}
