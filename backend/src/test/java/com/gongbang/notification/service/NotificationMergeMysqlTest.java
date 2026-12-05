package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.gongbang.notification.domain.Notification;
import com.gongbang.notification.domain.NotificationType;
import com.gongbang.notification.repository.NotificationRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
        properties = {
            "spring.autoconfigure.exclude=",
            "spring.datasource.url=${TEST_DATASOURCE_URL:}",
            "spring.datasource.username=${TEST_DATASOURCE_USERNAME:root}",
            "spring.datasource.password=${TEST_DATASOURCE_PASSWORD:}",
            "app.profile-storage=local"
        })
@EnabledIfEnvironmentVariable(named = "TEST_DATASOURCE_URL", matches = ".*_test.*")
@Transactional
class NotificationMergeMysqlTest {
    @Autowired NotificationRepository repository;
    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;

    @Test
    void 합쳐진알림은_DB에서도_최신시각으로정렬되고_보관기간이갱신된다() {
        jdbc.update("INSERT INTO member (status) VALUES ('ACTIVE')");
        Long receiver = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        var now = LocalDateTime.now().withNano(0);
        var old =
                repository.saveAndFlush(
                        new Notification(
                                receiver,
                                NotificationType.COMMENT,
                                null,
                                "POST",
                                1L,
                                "이전 댓글",
                                "/posts/1",
                                now.minusDays(31)));
        var other =
                repository.saveAndFlush(
                        new Notification(
                                receiver,
                                NotificationType.COMMENT,
                                null,
                                "POST",
                                2L,
                                "다른 댓글",
                                "/posts/2",
                                now.minusDays(1)));
        Long oldId = old.getId();
        Long otherId = other.getId();
        old.merge(null, 2, "새 댓글", now);
        em.flush();
        em.clear();

        var reloaded = repository.findById(oldId).orElseThrow();
        assertThat(reloaded.getCreatedAt()).isEqualTo(now);
        assertThat(reloaded.getGroupCount()).isEqualTo(2);
        assertThat(
                        repository
                                .findPage(
                                        receiver,
                                        false,
                                        List.of(NotificationType.COMMENT),
                                        PageRequest.of(0, 20))
                                .getContent())
                .extracting(Notification::getId)
                .containsExactly(oldId, otherId);
        assertThat(reloaded.getCreatedAt())
                .isAfter(now.minusDays(NotificationQueryService.KEEP_DAYS));
    }
}
