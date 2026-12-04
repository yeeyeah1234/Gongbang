package com.gongbang.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.post.service.PostCommandService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * REC-002 지원 취소와 PST-004 모집글 삭제가 동시에 들어와도 교착 없이 처리되는지 실제 MySQL로 확인한다.
 *
 * <p>환경 변수 TEST_DATASOURCE_URL이 있을 때만 돈다 (ApplicationAcceptMysqlTest와 같은 방식).
 */
@SpringBootTest(
        properties = {
            // test application.yml이 끈 DataSource·JPA·Flyway 자동 설정을 이 테스트에서만 다시 켠다.
            "spring.autoconfigure.exclude=",
            "spring.datasource.url=${TEST_DATASOURCE_URL:}",
            "spring.datasource.username=${TEST_DATASOURCE_USERNAME:root}",
            "spring.datasource.password=${TEST_DATASOURCE_PASSWORD:}",
            "spring.jpa.properties.hibernate.show_sql=false"
        })
@EnabledIfEnvironmentVariable(named = "TEST_DATASOURCE_URL", matches = ".*_test.*")
class ApplicationCancelMysqlTest {

    // 다른 테스트 데이터와 겹치지 않게 큰 번호를 쓴다
    private static final long AUTHOR_ID = 910_101L;
    private static final long APPLICANT_ID = 910_111L;
    private static final String MEMBERS = "(910101, 910111)";
    private static final int ROUNDS = 30;

    @Autowired private ApplicationCommandService applicationCommandService;
    @Autowired private PostCommandService postCommandService;
    @Autowired private JdbcTemplate jdbcTemplate;

    private final List<Long> postIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        for (long memberId : List.of(AUTHOR_ID, APPLICANT_ID)) {
            jdbcTemplate.update(
                    "INSERT INTO member (id, nickname, status) VALUES (?, ?, 'ACTIVE')",
                    memberId,
                    "t" + memberId);
        }
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM email_outbox WHERE receiver_id IN " + MEMBERS);
        jdbcTemplate.update("DELETE FROM notification WHERE receiver_id IN " + MEMBERS);
        for (Long postId : postIds) {
            jdbcTemplate.update("DELETE FROM application WHERE post_id = ?", postId);
            jdbcTemplate.update("DELETE FROM recruit_post WHERE id = ?", postId);
        }
        jdbcTemplate.update("DELETE FROM member WHERE id IN " + MEMBERS);
    }

    @Test
    @DisplayName("모집글 삭제와 지원 취소가 동시에 들어와도 교착이 나지 않는다 (PST-004 ④, REC-002)")
    void 삭제와_취소가_동시에_들어와도_교착이_없다() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < ROUNDS; round++) {
                long postId = insertPost();
                jdbcTemplate.update(
                        "INSERT INTO application (post_id, applicant_id) VALUES (?, ?)",
                        postId,
                        APPLICANT_ID);
                long applicationId =
                        jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
                CyclicBarrier barrier = new CyclicBarrier(2);

                Future<?> delete =
                        executor.submit(
                                together(
                                        barrier,
                                        () -> postCommandService.delete(AUTHOR_ID, postId)));
                Future<?> cancel =
                        executor.submit(
                                together(
                                        barrier,
                                        () ->
                                                applicationCommandService.cancel(
                                                        APPLICANT_ID, applicationId)));

                // 교착이면 여기서 ExecutionException이 난다. 취소가 늦으면 「이미 처리된 지원」은 정상이다
                delete.get(30, TimeUnit.SECONDS);
                cancel.get(30, TimeUnit.SECONDS);

                assertThat(
                                jdbcTemplate.queryForList(
                                        "SELECT status FROM application WHERE post_id = ?",
                                        String.class,
                                        postId))
                        .isSubsetOf("CLOSED");
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static Callable<Void> together(CyclicBarrier barrier, Runnable action) {
        return () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
                action.run();
            } catch (BusinessException expected) {
                // 늦게 온 쪽의 업무 오류
            }
            return null;
        };
    }

    private long insertPost() {
        jdbcTemplate.update(
                "INSERT INTO recruit_post (author_id, ext_contest_title, ext_category_id, ext_deadline,"
                        + " title, content, target_count, recruit_start_date, recruit_end_date)"
                        + " VALUES (?, '외부', 1, '2099-12-31', '동시 취소 테스트', '내용', 3,"
                        + " '2026-11-01', '2099-12-01')",
                AUTHOR_ID);
        long postId = jdbcTemplate.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        postIds.add(postId);
        return postId;
    }
}
