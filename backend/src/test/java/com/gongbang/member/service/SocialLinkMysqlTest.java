package com.gongbang.member.service;

import static org.assertj.core.api.Assertions.*;

import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.LoginType;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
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
class SocialLinkMysqlTest {
    @Autowired MemberService members;
    @Autowired JdbcTemplate jdbc;
    final List<Long> ids = new ArrayList<>();

    Long member() {
        String email = UUID.randomUUID() + "@test.local";
        jdbc.update(
                "INSERT INTO member(email,nickname,status,role,login_type) VALUES (?,?,'ACTIVE','USER','EMAIL')",
                email,
                "t" + UUID.randomUUID().toString().substring(0, 8));
        Long id = jdbc.queryForObject("SELECT id FROM member WHERE email=?", Long.class, email);
        ids.add(id);
        return id;
    }

    @AfterEach
    void clean() {
        ids.forEach(id -> jdbc.update("DELETE FROM member WHERE id=?", id));
    }

    @Test
    void emailAccountCanLinkBothProvidersWithoutChangingOriginalLogin() {
        Long id = member();
        String google = UUID.randomUUID().toString(), kakao = UUID.randomUUID().toString();
        members.linkSocial(id, LoginType.GOOGLE, google);
        members.linkSocial(id, LoginType.KAKAO, kakao);
        assertThat(members.findBySocialId(LoginType.GOOGLE, google).orElseThrow().getId())
                .isEqualTo(id);
        assertThat(members.findBySocialId(LoginType.KAKAO, kakao).orElseThrow().getId())
                .isEqualTo(id);
        assertThat(members.getActiveMember(id).getLoginType()).isEqualTo(LoginType.EMAIL);
        assertThatThrownBy(() -> members.linkSocial(id, LoginType.GOOGLE, "replace"))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void concurrentLinkOfSameProviderAccountHasOnlyOneOwner() throws Exception {
        Long first = member(), second = member();
        String providerId = UUID.randomUUID().toString();
        var executor = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var tasks = new ArrayList<Future<Boolean>>();
            for (Long id : List.of(first, second))
                tasks.add(
                        executor.submit(
                                () -> {
                                    start.await();
                                    try {
                                        members.linkSocial(id, LoginType.GOOGLE, providerId);
                                        return true;
                                    } catch (BusinessException e) {
                                        return false;
                                    }
                                }));
            start.countDown();
            int successes = 0;
            for (var task : tasks) if (task.get(15, TimeUnit.SECONDS)) successes++;
            assertThat(successes).isEqualTo(1);
            assertThat(
                            jdbc.queryForObject(
                                    "SELECT COUNT(*) FROM member WHERE google_id=?",
                                    Long.class,
                                    providerId))
                    .isEqualTo(1);
        } finally {
            executor.shutdownNow();
            executor.awaitTermination(5, TimeUnit.SECONDS);
        }
    }
}
