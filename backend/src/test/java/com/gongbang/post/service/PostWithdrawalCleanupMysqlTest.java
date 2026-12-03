package com.gongbang.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.gongbang.application.service.ApplicationCommandService;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** MY-11 탈퇴 정리를 실제 MySQL에서 확인한다. 탈퇴 흐름처럼 READ COMMITTED에서 모집글을 먼저 잠그고 정리한다. */
@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=",
            "spring.datasource.url=${TEST_DATASOURCE_URL:}",
            "spring.datasource.username=${TEST_DATASOURCE_USERNAME:root}",
            "spring.datasource.password=${TEST_DATASOURCE_PASSWORD:}",
            "spring.jpa.properties.hibernate.show_sql=false",
            "app.profile-storage=local"
        })
@EnabledIfEnvironmentVariable(named = "TEST_DATASOURCE_URL", matches = ".*_test.*")
class PostWithdrawalCleanupMysqlTest {
    @Autowired PostCommandService posts;
    @Autowired ApplicationCommandService applications;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;

    private final List<Long> memberIds = new ArrayList<>();
    private final List<Long> postIds = new ArrayList<>();

    @AfterEach
    void clean() {
        for (Long member : memberIds) {
            jdbc.update("DELETE FROM email_outbox WHERE receiver_id = ?", member);
            jdbc.update("DELETE FROM notification WHERE receiver_id = ?", member);
        }
        for (Long post : postIds) {
            jdbc.update("DELETE FROM team_invitation WHERE post_id = ?", post);
            jdbc.update("DELETE FROM application WHERE post_id = ?", post);
            jdbc.update("DELETE FROM recruit_post WHERE id = ?", post);
        }
        for (Long member : memberIds) {
            jdbc.update("DELETE FROM member WHERE id = ?", member);
        }
    }

    private long insert(String sql, Object... args) {
        var key = new GeneratedKeyHolder();
        jdbc.update(
                connection -> {
                    var statement =
                            connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                    for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
                    return statement;
                },
                key);
        return key.getKey().longValue();
    }

    private long member() {
        long id =
                insert(
                        "INSERT INTO member (nickname) VALUES (?)",
                        "w" + UUID.randomUUID().toString().substring(0, 8));
        memberIds.add(id);
        return id;
    }

    private long post(long author, String status) {
        long id =
                insert(
                        "INSERT INTO recruit_post (author_id, ext_contest_title, ext_category_id,"
                                + " ext_deadline, title, content, target_count, status,"
                                + " recruit_start_date, recruit_end_date)"
                                + " VALUES (?, '탈퇴 공모전', (SELECT id FROM category WHERE code ="
                                + " 'PLANNING'), '2099-12-31', '탈퇴 정리', '내용', 4, ?,"
                                + " '2026-11-01', '2099-12-01')",
                        author,
                        status);
        postIds.add(id);
        return id;
    }

    private long apply(long post, long member, String status) {
        return insert(
                "INSERT INTO application (post_id, applicant_id, status) VALUES (?, ?, ?)",
                post,
                member,
                status);
    }

    private List<String> statuses(String table, long post) {
        return jdbc.queryForList(
                "SELECT status FROM " + table + " WHERE post_id = ? ORDER BY id",
                String.class,
                post);
    }

    private String postStatus(long post) {
        return jdbc.queryForObject(
                "SELECT status FROM recruit_post WHERE id = ?", String.class, post);
    }

    /** 탈퇴 흐름이 하는 순서: 정리할 글 읽기 → ID 순서로 잠금 → (잠근 뒤 할 일) → 정리 */
    private void withdraw(long member, Runnable afterLock) {
        var tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.executeWithoutResult(
                state -> {
                    List<Long> ids = posts.findPostIdsForWithdrawal(member);
                    ids.forEach(posts::lockForWithdrawal);
                    afterLock.run();
                    posts.cleanUpForWithdrawal(member, ids, LocalDateTime.now());
                });
    }

    @Test
    @DisplayName("대기 지원은 지우고(다시 지원 가능), 작성한 모집중 글만 모집완료로 닫는다")
    void 지원_삭제와_모집완료() {
        long leaver = member(), author = member(), other = member(), invitee = member();
        long mine = post(leaver, "RECRUITING");
        apply(mine, other, "PENDING");
        insert(
                "INSERT INTO team_invitation (post_id, inviter_id, invitee_id) VALUES (?, ?, ?)",
                mine,
                leaver,
                invitee);
        long done = post(leaver, "COMPLETED");
        long deleted = post(leaver, "RECRUITING");
        jdbc.update("UPDATE recruit_post SET deleted_at = NOW() WHERE id = ?", deleted);
        long waiting = post(author, "RECRUITING");
        apply(waiting, leaver, "PENDING");
        apply(waiting, other, "PENDING");
        long rejected = post(author, "RECRUITING");
        apply(rejected, leaver, "REJECTED");

        withdraw(leaver, () -> {});

        assertThat(postStatus(mine)).isEqualTo("COMPLETED");
        assertThat(statuses("application", mine)).containsExactly("REJECTED");
        assertThat(statuses("team_invitation", mine)).containsExactly("CANCELED");
        assertThat(
                        jdbc.queryForList(
                                "SELECT type FROM notification WHERE receiver_id = ?",
                                String.class,
                                other))
                .containsExactly("APPLY_REJECTED");
        assertThat(postStatus(done)).isEqualTo("COMPLETED");
        assertThat(postStatus(deleted)).isEqualTo("RECRUITING");
        // 남의 글: 모집중 그대로, 탈퇴 회원의 대기 지원만 사라지고 처리된 지원은 남는다
        assertThat(postStatus(waiting)).isEqualTo("RECRUITING");
        assertThat(statuses("application", waiting)).containsExactly("PENDING");
        assertThat(statuses("application", rejected)).containsExactly("REJECTED");
        // 계정을 복원한 것처럼 다시 지원하면 받아진다
        applications.apply(leaver, waiting);
        assertThat(statuses("application", waiting)).containsExactly("PENDING", "PENDING");
    }

    @Test
    @DisplayName("잠근 뒤 새 지원이 생기면 400으로 모두 되돌린다")
    void 새_지원이_생기면_되돌린다() {
        long leaver = member(), author = member();
        long mine = post(leaver, "RECRUITING");
        long first = post(author, "RECRUITING");
        apply(first, leaver, "PENDING");
        long late = post(author, "RECRUITING");
        var pool = Executors.newSingleThreadExecutor();
        try {
            assertThatThrownBy(
                            () ->
                                    withdraw(
                                            leaver,
                                            () -> {
                                                try {
                                                    pool.submit(
                                                                    () ->
                                                                            apply(
                                                                                    late, leaver,
                                                                                    "PENDING"))
                                                            .get(10, TimeUnit.SECONDS);
                                                } catch (Exception e) {
                                                    throw new IllegalStateException(e);
                                                }
                                            }))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        } finally {
            pool.shutdownNow();
        }
        assertThat(postStatus(mine)).isEqualTo("RECRUITING");
        assertThat(statuses("application", first)).containsExactly("PENDING");
    }

    @Test
    @DisplayName("탈퇴 정리와 겹친 수락은 기다린 뒤, 지운 지원은 404로 끝난다")
    void 지원자_탈퇴와_수락() throws Exception {
        long leaver = member(), author = member();
        long target = post(author, "RECRUITING");
        long application = apply(target, leaver, "PENDING");

        assertThat(raceWithAccept(leaver, author, application))
                .isEqualTo(ErrorCode.APPLICATION_NOT_FOUND);
        assertThat(statuses("application", target)).isEmpty();
        assertThat(postStatus(target)).isEqualTo("RECRUITING");
    }

    @Test
    @DisplayName("작성자 탈퇴 정리와 겹친 수락은 기다린 뒤 409로 끝나고 팀이 생기지 않는다")
    void 작성자_탈퇴와_수락() throws Exception {
        long leaver = member(), applicant = member();
        long mine = post(leaver, "RECRUITING");
        long application = apply(mine, applicant, "PENDING");

        assertThat(raceWithAccept(leaver, leaver, application))
                .isIn(ErrorCode.POST_COMPLETED, ErrorCode.ALREADY_PROCESSED);
        assertThat(postStatus(mine)).isEqualTo("COMPLETED");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM team WHERE post_id = ?", Integer.class, mine))
                .isZero();
    }

    /** 탈퇴 정리가 모집글을 잠근 동안 수락을 보내고, 수락이 끝나지 않고 기다리는지 확인한 뒤 수락의 오류를 돌려준다. */
    private ErrorCode raceWithAccept(long leaver, long acceptor, long application)
            throws Exception {
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var withdrawal =
                    pool.submit(
                            () ->
                                    withdraw(
                                            leaver,
                                            () -> {
                                                locked.countDown();
                                                try {
                                                    release.await(20, TimeUnit.SECONDS);
                                                } catch (InterruptedException e) {
                                                    throw new IllegalStateException(e);
                                                }
                                            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            var accept = pool.submit(() -> applications.accept(acceptor, application));
            assertThatThrownBy(() -> accept.get(1, TimeUnit.SECONDS))
                    .isInstanceOf(TimeoutException.class);
            release.countDown();
            withdrawal.get(20, TimeUnit.SECONDS);
            try {
                accept.get(20, TimeUnit.SECONDS);
                throw new AssertionError("수락이 성공했습니다");
            } catch (java.util.concurrent.ExecutionException e) {
                return ((BusinessException) e.getCause()).getErrorCode();
            }
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
}
