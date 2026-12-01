package com.gongbang.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.gongbang.application.service.ApplicationCommandService;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;

/** #191: 각 수락이 상대 지원자에게 자동 거절 알림을 보내도 회원 FK 잠금이 교착하지 않는다. */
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
class CrossRejectMysqlTest {
    @Autowired ApplicationCommandService applications;
    @Autowired JdbcTemplate jdbc;
    @SpyBean RecruitNotifier notifier;
    private final List<Long> members = new ArrayList<>();
    private final List<Long> posts = new ArrayList<>();
    private Long contestId;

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
                        "INSERT INTO member (nickname, status) VALUES (?, 'ACTIVE')",
                        "r" + UUID.randomUUID().toString().substring(0, 8));
        members.add(id);
        return id;
    }

    private long post(long author) {
        long id =
                insert(
                        "INSERT INTO recruit_post (author_id, contest_id, title, content, target_count, recruit_start_date, recruit_end_date)"
                                + " VALUES (?, ?, 'cross reject', 'x', 2, '2026-11-01', '2099-12-01')",
                        author,
                        contestId);
        posts.add(id);
        return id;
    }

    private long apply(long post, long member) {
        return insert(
                "INSERT INTO application (post_id, applicant_id) VALUES (?, ?)", post, member);
    }

    @AfterEach
    void clean() {
        for (long member : members) {
            jdbc.update("DELETE FROM email_outbox WHERE receiver_id = ?", member);
            jdbc.update("DELETE FROM notification WHERE receiver_id = ?", member);
        }
        for (long post : posts) {
            String teams = "SELECT id FROM team WHERE post_id = ?";
            String rooms = "SELECT id FROM chat_room WHERE team_id IN (" + teams + ")";
            jdbc.update("DELETE FROM chat_message WHERE chat_room_id IN (" + rooms + ")", post);
            jdbc.update("DELETE FROM chat_room_member WHERE chat_room_id IN (" + rooms + ")", post);
            jdbc.update("DELETE FROM chat_room WHERE team_id IN (" + teams + ")", post);
            jdbc.update(
                    "DELETE FROM scheduled_notification WHERE target_type = 'EVENT' AND target_id IN"
                            + " (SELECT id FROM calendar_event WHERE team_id IN ("
                            + teams
                            + "))",
                    post);
            jdbc.update("DELETE FROM calendar_event WHERE team_id IN (" + teams + ")", post);
            jdbc.update("DELETE FROM team_member WHERE team_id IN (" + teams + ")", post);
            jdbc.update("DELETE FROM team WHERE post_id = ?", post);
            jdbc.update("DELETE FROM application WHERE post_id = ?", post);
            jdbc.update("DELETE FROM recruit_post WHERE id = ?", post);
        }
        if (contestId != null) jdbc.update("DELETE FROM contest WHERE id = ?", contestId);
        for (long member : members) jdbc.update("DELETE FROM member WHERE id = ?", member);
    }

    @Test
    void 교차자동거절을동반하는_동시수락은_둘다커밋된다() throws Exception {
        long author1 = member(), author2 = member(), b = member(), c = member();
        contestId =
                insert(
                        "INSERT INTO contest (source_url, source_site, title, category_id, end_date)"
                                + " VALUES (?, 'WEVITY', 'cross reject', 1, '2099-12-31')",
                        "https://test.local/cross-reject/" + UUID.randomUUID());
        long post1 = post(author1), post2 = post(author2);
        long b1 = apply(post1, b);
        apply(post1, c);
        long c2 = apply(post2, c);
        apply(post2, b);

        var barrier = new CyclicBarrier(2);
        doAnswer(
                        invocation -> {
                            barrier.await(15, TimeUnit.SECONDS);
                            return invocation.callRealMethod();
                        })
                .when(notifier)
                .rejected(any(), any(), any());

        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> applications.accept(author1, b1));
            var second = pool.submit(() -> applications.accept(author2, c2));
            // 예외를 출력만 하고 삼키지 않는다. 어느 한 요청의 롤백도 테스트 실패다.
            assertThat(first.get(40, TimeUnit.SECONDS)).isNotNull();
            assertThat(second.get(40, TimeUnit.SECONDS)).isNotNull();
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(45, TimeUnit.SECONDS)).isTrue();
        }
        for (long post : posts) {
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT status FROM recruit_post WHERE id = ?",
                                    String.class,
                                    post))
                    .isEqualTo("COMPLETED");
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT current_count FROM recruit_post WHERE id = ?",
                                    Integer.class,
                                    post))
                    .isEqualTo(2);
            assertThat(
                            jdbc.queryForList(
                                    "SELECT status FROM application WHERE post_id = ?",
                                    String.class,
                                    post))
                    .containsExactlyInAnyOrder("ACCEPTED", "REJECTED");
            assertThat(
                            jdbc.queryForList(
                                    "SELECT type FROM notification WHERE target_type = 'POST' AND target_id = ?",
                                    String.class,
                                    post))
                    .containsExactlyInAnyOrder("APPLY_ACCEPTED", "APPLY_REJECTED");
        }
        assertThat(
                        jdbc.queryForList(
                                "SELECT tm.member_id FROM team_member tm JOIN team t ON t.id = tm.team_id"
                                        + " WHERE t.post_id = ? AND tm.left_at IS NULL",
                                Long.class,
                                post1))
                .containsExactlyInAnyOrder(author1, b);
        assertThat(
                        jdbc.queryForList(
                                "SELECT tm.member_id FROM team_member tm JOIN team t ON t.id = tm.team_id"
                                        + " WHERE t.post_id = ? AND tm.left_at IS NULL",
                                Long.class,
                                post2))
                .containsExactlyInAnyOrder(author2, c);
    }
}
