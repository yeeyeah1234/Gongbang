package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.gongbang.member.service.MarketingConsentService;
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
class NewContestDigestMysqlTest {
    @Autowired NewContestDigestService service;
    @Autowired MarketingConsentService consent;
    @Autowired JdbcTemplate jdbc;

    @Test
    void 신규등록_시간과_분야를_필터하고_동시예약을_한통으로_제한한다() throws Exception {
        String token = UUID.randomUUID().toString();
        String email = token + "@test.local";
        LocalDate day = LocalDate.of(2099, 1, 2);
        jdbc.update("insert into member(email,status) values (?,'ACTIVE')", email);
        Long member = jdbc.queryForObject("select id from member where email=?", Long.class, email);
        var categories =
                jdbc.queryForList("select id from category order by id limit 2", Long.class);
        assertThat(categories).hasSize(2);
        var pool = Executors.newFixedThreadPool(3);
        var start = new CountDownLatch(1);
        try {
            jdbc.update(
                    "insert into member_interest(member_id,category_id) values (?,?)",
                    member,
                    categories.get(0));
            jdbc.update(
                    "insert into terms_agreement(member_id,terms_type,terms_version,agreed,agreed_at) values (?,'MARKETING','1.3',true,?)",
                    member,
                    day.minusDays(2).atStartOfDay());
            for (int i = 0; i < 5; i++) {
                var created =
                        switch (i) {
                            case 0 -> day.minusDays(1).atTime(9, 0);
                            case 1 -> day.atTime(8, 59);
                            case 2 -> day.atTime(9, 0);
                            case 3 -> day.minusDays(1).atTime(8, 59);
                            default -> day.atTime(8, 0);
                        };
                jdbc.update(
                        "insert into contest(source_url,source_site,title,category_id,end_date,created_at) values (?,'TEST',?,?,?,?)",
                        "https://example.test/" + token + "/" + i,
                        "digest-" + i,
                        categories.get(i == 4 ? 1 : 0),
                        day.plusDays(1),
                        created);
            }
            Callable<Void> task =
                    () -> {
                        start.await();
                        service.enqueue(member, day);
                        return null;
                    };
            var a = pool.submit(task);
            var b = pool.submit(task);
            var c = pool.submit(task);
            start.countDown();
            a.get(20, TimeUnit.SECONDS);
            b.get(20, TimeUnit.SECONDS);
            c.get(20, TimeUnit.SECONDS);
            var bodies =
                    jdbc.queryForList(
                            "select body from email_outbox where receiver_id=?",
                            String.class,
                            member);
            assertThat(bodies).hasSize(1);
            assertThat(bodies.get(0))
                    .contains("digest-0", "digest-1")
                    .doesNotContain("digest-2", "digest-3", "digest-4");
            consent.update(member, false);
            assertThat(consent.recipient(member)).isNull();
            consent.update(member, true);
            assertThat(consent.recipient(member)).isNotNull();
            jdbc.update("update member set status='WITHDRAWN' where id=?", member);
            assertThat(consent.recipient(member)).isNull();
        } finally {
            start.countDown();
            pool.shutdownNow();
            pool.awaitTermination(20, TimeUnit.SECONDS);
            jdbc.update("delete from email_outbox where receiver_id=?", member);
            jdbc.update(
                    "delete from contest where source_url like ?",
                    "https://example.test/" + token + "/%");
            jdbc.update("delete from member where id=?", member);
        }
    }
}
