package com.gongbang.admin.service;

import static org.assertj.core.api.Assertions.*;

import com.gongbang.admin.repository.AdminActivityRepository;
import com.gongbang.member.service.SeniorAdminAccessService;
import java.util.*;
import org.junit.jupiter.api.*;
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
class SeniorAdminMysqlTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminActivityWriter writer;
    @Autowired AdminActivityRepository activities;
    @Autowired SeniorAdminAccessService seniorAccess;

    Long admin(boolean senior) {
        String email = UUID.randomUUID() + "@test.local";
        jdbc.update(
                "INSERT INTO member(email,nickname,status,role,login_type,senior_admin) VALUES (?,?,'ACTIVE','ADMIN','EMAIL',?)",
                email,
                "t" + UUID.randomUUID().toString().substring(0, 8),
                senior);
        return jdbc.queryForObject("SELECT id FROM member WHERE email=?", Long.class, email);
    }

    @Test
    void privateRowsAreExcludedFromPaginationAndCountsAndRemainPrivate() {
        var senior = admin(true);
        var general = admin(false);
        String action = "TEST_" + UUID.randomUUID().toString().substring(0, 8);
        assertThat(seniorAccess.isSeniorAdmin(senior)).isTrue();
        assertThat(seniorAccess.isSeniorAdmin(general)).isFalse();
        writer.record(senior, action, "MEMBER", general, "private");
        writer.record(general, action, "MEMBER", senior, "normal");
        activities.flush();
        var visible = activities.findVisible(false, action, PageRequest.of(0, 1));
        assertThat(visible.getTotalElements()).isEqualTo(1);
        assertThat(visible.getContent()).extracting(a -> a.getReason()).containsExactly("normal");
        assertThat(activities.findVisible(true, action, PageRequest.of(0, 1)).getTotalElements())
                .isEqualTo(2);
        jdbc.update("UPDATE member SET senior_admin=false WHERE id=?", senior);
        assertThat(activities.findVisible(false, action, PageRequest.of(0, 20)).getTotalElements())
                .isEqualTo(1);
    }
}
