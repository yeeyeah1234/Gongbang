package com.gongbang.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.gongbang.member.dto.ApplicantProfile;
import com.gongbang.member.repository.MemberRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
class ApplicantProfileMysqlTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired MemberRepository repository;
    @Autowired MemberService service;

    ApplicantProfile member(String status) {
        String nickname = "p" + UUID.randomUUID().toString().substring(0, 8);
        String photo = "/profiles/" + nickname + ".png";
        String major = "컴퓨터공학";
        String bio = "지원자 소개 " + nickname;
        jdbc.update(
                "INSERT INTO member (nickname, status, profile_image_url, major, bio) VALUES (?, ?, ?, ?, ?)",
                nickname,
                status,
                photo,
                major,
                bio);
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return new ApplicantProfile(id, nickname, photo, major, bio);
    }

    @Test
    void 실제쿼리는_ACTIVE만조회하고_공개필드를정확히매핑한다() {
        var active = member("ACTIVE");
        var withdrawn = member("WITHDRAWN");
        var deleted = member("DELETED");
        var missing = member("ACTIVE");
        jdbc.update("DELETE FROM member WHERE id = ?", missing.memberId());
        var ids =
                List.of(
                        active.memberId(),
                        withdrawn.memberId(),
                        deleted.memberId(),
                        missing.memberId());

        assertThat(repository.findActiveApplicantProfiles(ids)).containsExactly(active);

        var result = service.getApplicantProfiles(ids);
        assertThat(result).hasSize(4).containsEntry(active.memberId(), active);
        for (Long id : List.of(withdrawn.memberId(), deleted.memberId(), missing.memberId())) {
            assertThat(result).containsEntry(id, new ApplicantProfile(id, null, null, null, null));
        }
    }
}
