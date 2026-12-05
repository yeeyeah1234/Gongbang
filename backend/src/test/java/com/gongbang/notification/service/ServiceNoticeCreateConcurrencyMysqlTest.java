package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.gongbang.auth.domain.LoginMember;
import com.gongbang.member.domain.*;
import com.gongbang.member.service.MemberService;
import com.gongbang.notification.dto.ServiceNoticeRequest;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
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
class ServiceNoticeCreateConcurrencyMysqlTest {
    @Autowired ServiceNoticeService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @MockBean MemberService members;
    @MockBean EmailDispatcher dispatcher;

    @Test
    void 두관리자의동시요청도_공지_알림_메일_감사기록을_한번만_만든다() throws Exception {
        var tx = new TransactionTemplate(transactions);
        var actors = new ArrayList<Long>();
        var title = "notice-" + UUID.randomUUID().toString().substring(0, 8);
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        for (int i = 0; i < 2; i++)
            actors.add(
                    tx.execute(
                            s -> {
                                jdbc.update(
                                        "insert into member(status,role) values ('ACTIVE','ADMIN')");
                                return jdbc.queryForObject("select last_insert_id()", Long.class);
                            }));
        try {
            for (Long actor : actors) {
                var member = Member.createEmailMember("fixture@example.test", "hash", "관리자");
                org.springframework.test.util.ReflectionTestUtils.setField(member, "id", actor);
                member.grantAdmin();
                when(members.getActiveMember(actor)).thenReturn(member);
                when(members.findActiveMember(actor)).thenReturn(Optional.of(member));
            }
            when(members.findActiveMemberIds()).thenReturn(actors);
            var request = new ServiceNoticeRequest(title, "같은 본문", true, true);
            var futures = new ArrayList<Future<Long>>();
            for (Long actor : actors)
                futures.add(
                        pool.submit(
                                () -> {
                                    if (!start.await(5, TimeUnit.SECONDS))
                                        throw new IllegalStateException();
                                    return service.create(
                                            new LoginMember(actor, MemberRole.ADMIN), request);
                                }));
            start.countDown();
            Long id = futures.get(0).get(20, TimeUnit.SECONDS);
            assertThat(futures.get(1).get(20, TimeUnit.SECONDS)).isEqualTo(id);
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from service_notice where title=?",
                                    Integer.class,
                                    title))
                    .isEqualTo(1);
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from notification where target_type='SERVICE_NOTICE' and target_id=?",
                                    Integer.class,
                                    id))
                    .isEqualTo(2);
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from email_outbox where mail_type='POLICY_NOTICE' and subject=?",
                                    Integer.class,
                                    "[공방] " + title))
                    .isEqualTo(2);
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from admin_activity where action='NOTICE_CREATE' and target_id=?",
                                    Integer.class,
                                    id))
                    .isEqualTo(1);
            var admin = new LoginMember(actors.get(0), MemberRole.ADMIN);
            assertThat(
                            service.create(
                                    admin,
                                    new ServiceNoticeRequest(
                                            " " + title + " ", " 같은 본문 ", true, true)))
                    .isEqualTo(id);
            assertThat(service.create(admin, new ServiceNoticeRequest(title, "다른 본문", true, true)))
                    .isNotEqualTo(id);
            Long siteOnly =
                    service.create(admin, new ServiceNoticeRequest(title, "같은 본문", true, false));
            assertThat(siteOnly).isNotEqualTo(id);
            assertThat(
                            service.create(
                                    admin, new ServiceNoticeRequest(title, "같은 본문", false, false)))
                    .isNotEqualTo(siteOnly);
            var retryRequest = new ServiceNoticeRequest(title, "롤백 후 재시도", false, false);
            Long rolledBack =
                    tx.execute(
                            status -> {
                                Long created = service.create(admin, retryRequest);
                                status.setRollbackOnly();
                                return created;
                            });
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from service_notice where id=?",
                                    Integer.class,
                                    rolledBack))
                    .isZero();
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from notification where target_type='SERVICE_NOTICE' and target_id=?",
                                    Integer.class,
                                    rolledBack))
                    .isZero();
            assertThat(service.create(admin, retryRequest)).isNotEqualTo(rolledBack);
            jdbc.update(
                    "update service_notice set created_at=date_sub(now(), interval 2 minute) where id=?",
                    id);
            Long later = service.create(admin, request);
            assertThat(later).isNotEqualTo(id);
            service.delete(admin, later);
            assertThat(service.create(admin, request)).isNotEqualTo(later);
        } finally {
            start.countDown();
            pool.shutdownNow();
            pool.awaitTermination(20, TimeUnit.SECONDS);
            jdbc.update("delete from email_outbox where subject=?", "[공방] " + title);
            jdbc.update(
                    "delete from notification where target_type='SERVICE_NOTICE' and target_id in (select id from service_notice where title=?)",
                    title);
            jdbc.update(
                    "delete from admin_activity where target_type='SERVICE_NOTICE' and target_id in (select id from service_notice where title=?)",
                    title);
            jdbc.update("delete from service_notice where title=?", title);
            for (Long actor : actors) jdbc.update("delete from member where id=?", actor);
        }
    }
}
