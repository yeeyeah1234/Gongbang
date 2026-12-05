package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.gongbang.notification.domain.NotificationType;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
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
class CommentGroupingConcurrencyMysqlTest {
    @Autowired NotificationService service;
    @Autowired NotificationQueryService queries;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    private final List<Long> members = new ArrayList<>();
    private long target;

    @BeforeEach
    void prepare() {
        var tx = new TransactionTemplate(transactions);
        for (int i = 0; i < 4; i++) {
            members.add(
                    tx.execute(
                            s -> {
                                jdbc.update(
                                        "insert into member(status,nickname) values ('ACTIVE',?)",
                                        UUID.randomUUID().toString().substring(0, 8));
                                return jdbc.queryForObject("select last_insert_id()", Long.class);
                            }));
        }
        target = members.get(0);
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from notification where receiver_id=?", members.get(0));
        jdbc.update("delete from notification_group_lock where target_id=?", target);
        for (Long id : members) jdbc.update("delete from member where id=?", id);
    }

    private long send(String targetType, NotificationType type, Long actor) {
        return service.send(
                        members.get(0), type, actor, targetType, target, "댓글", "/posts/" + target)
                .orElseThrow()
                .getId();
    }

    @ParameterizedTest
    @CsvSource({"POST,COMMENT", "POST,REPLY", "BOARD_POST,COMMENT", "BOARD_POST,REPLY"})
    void 같은사람의반복과_A_B_A를_서로다른사람수로센다(String targetType, NotificationType type) {
        long id = send(targetType, type, members.get(1));
        assertThat(send(targetType, type, members.get(1))).isEqualTo(id);
        assertThat(
                        jdbc.queryForObject(
                                "select group_count from notification where id=?",
                                Integer.class,
                                id))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select message from notification where id=?", String.class, id))
                .doesNotContain("외");
        send(targetType, type, members.get(2));
        send(targetType, type, members.get(1));
        assertThat(
                        jdbc.queryForObject(
                                "select group_count from notification where id=?",
                                Integer.class,
                                id))
                .isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "select message from notification where id=?", String.class, id))
                .contains("외 1명이");
        queries.markRead(members.get(0), id);
        long next = send(targetType, type, members.get(3));
        assertThat(next).isNotEqualTo(id);
        queries.delete(members.get(0), id);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from notification_actor where notification_id=?",
                                Integer.class,
                                id))
                .isZero();
    }

    @ParameterizedTest
    @CsvSource({
        "POST,COMMENT,false",
        "POST,REPLY,false",
        "BOARD_POST,COMMENT,false",
        "BOARD_POST,REPLY,false",
        "POST,COMMENT,true",
        "BOARD_POST,COMMENT,true"
    })
    void 첫댓글을동시에보내도_한알림과_정확한사람수로묶는다(String targetType, NotificationType type, boolean sameActor)
            throws Exception {
        var pool = Executors.newFixedThreadPool(3);
        var start = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<Long>>();
            for (int i = 1; i < 4; i++) {
                Long actor = members.get(sameActor ? 1 : i);
                futures.add(
                        pool.submit(
                                () -> {
                                    if (!start.await(5, TimeUnit.SECONDS))
                                        throw new IllegalStateException();
                                    return send(targetType, type, actor);
                                }));
            }
            start.countDown();
            var ids = new HashSet<Long>();
            for (var future : futures) ids.add(future.get(20, TimeUnit.SECONDS));
            assertThat(ids).hasSize(1);
            long id = ids.iterator().next();
            assertThat(
                            jdbc.queryForObject(
                                    "select group_count from notification where id=?",
                                    Integer.class,
                                    id))
                    .isEqualTo(sameActor ? 1 : 3);
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from notification where receiver_id=?",
                                    Integer.class,
                                    members.get(0)))
                    .isEqualTo(1);
        } finally {
            start.countDown();
            pool.shutdownNow();
            pool.awaitTermination(20, TimeUnit.SECONDS);
        }
    }

    @Test
    void 롤백후_정상재시도와_글종류간분리를_유지한다() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        s -> {
                            send("POST", NotificationType.COMMENT, members.get(1));
                            s.setRollbackOnly();
                        });
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from notification where receiver_id=?",
                                Integer.class,
                                members.get(0)))
                .isZero();
        long post = send("POST", NotificationType.COMMENT, members.get(1));
        long board = send("BOARD_POST", NotificationType.COMMENT, members.get(1));
        assertThat(post).isNotEqualTo(board);
        assertThat(queries.unreadCount(members.get(0))).isEqualTo(2);
    }
}
