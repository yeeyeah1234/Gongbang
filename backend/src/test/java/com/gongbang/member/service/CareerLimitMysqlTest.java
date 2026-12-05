package com.gongbang.member.service;

import static org.assertj.core.api.Assertions.*;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.dto.CareerRequest;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=",
            "spring.datasource.url=${TEST_DATASOURCE_URL:}",
            "spring.datasource.username=${TEST_DATASOURCE_USERNAME:root}",
            "spring.datasource.password=${TEST_DATASOURCE_PASSWORD:}",
            "app.profile-storage=local"
        })
@EnabledIfEnvironmentVariable(named = "TEST_DATASOURCE_URL", matches = ".*_test.*")
class CareerLimitMysqlTest {
    @Autowired HistoryService history;
    @Autowired JdbcTemplate jdbc;

    @Test
    void 경력19개에서동시에세건추가해도20개를넘지않는다() throws Exception {
        String email = UUID.randomUUID() + "@test.local";
        jdbc.update("INSERT INTO member(email,status) VALUES (?,'ACTIVE')", email);
        Long member = jdbc.queryForObject("SELECT id FROM member WHERE email=?", Long.class, email);
        var pool = Executors.newFixedThreadPool(3);
        var start = new CountDownLatch(1);
        try {
            var request = new CareerRequest("기관", "역할", LocalDate.of(2026, 1, 1), null, null, null);
            for (int i = 0; i < 19; i++) history.addCareer(member, request);
            Callable<Boolean> add =
                    () -> {
                        start.await();
                        try {
                            history.addCareer(member, request);
                            return true;
                        } catch (BusinessException ex) {
                            assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.CAREER_LIMIT);
                            return false;
                        }
                    };
            var a = pool.submit(add);
            var b = pool.submit(add);
            var c = pool.submit(add);
            start.countDown();
            assertThat(
                            java.util.List.of(
                                    a.get(15, TimeUnit.SECONDS),
                                    b.get(15, TimeUnit.SECONDS),
                                    c.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false, false);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM career WHERE member_id=?",
                                    Integer.class,
                                    member))
                    .isEqualTo(20);
        } finally {
            start.countDown();
            pool.shutdownNow();
            pool.awaitTermination(20, TimeUnit.SECONDS);
            jdbc.update("DELETE FROM career WHERE member_id=?", member);
            jdbc.update("DELETE FROM member WHERE id=?", member);
        }
    }
}
