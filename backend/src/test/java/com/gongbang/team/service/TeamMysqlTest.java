package com.gongbang.team.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

/**
 * 실제 MySQL에서 쿼리 의미와 행 잠금을 확인한다. Mockito로는 확인할 수 없는 부분만 둔다.
 *
 * <p>환경 변수 TEST_DATASOURCE_URL이 있을 때만 돈다. 반드시 테스트 전용 스키마(예: gongbang_test)를 가리키게 한다. Flyway가 V1부터
 * 적용하고, 테스트가 끝날 때마다 이 테스트가 만든 팀의 채팅·팀원·팀 행과 회원 행만 지운다 (모집글 행은 만들지 않는다).
 *
 * <p>개발용 DB를 지우지 않도록 스키마 이름에 _test가 없으면 건너뜀 (TEST_DATASOURCE_URL에 _test가 있어야 돈다).
 *
 * <pre>
 * TEST_DATASOURCE_URL=jdbc:mysql://localhost:3306/gongbang_test?serverTimezone=Asia/Seoul
 * TEST_DATASOURCE_USERNAME=root   (없으면 root)
 * TEST_DATASOURCE_PASSWORD=...    (없으면 빈 값)
 * </pre>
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
class TeamMysqlTest {

    // team.post_id는 FK가 없고 UNIQUE라 다른 테스트·이전 실행이 남긴 팀과 겹치지 않는 큰 번호를 쓴다
    private static final AtomicLong POST_ID_SEQ =
            new AtomicLong(9_500_000_000L + (System.currentTimeMillis() % 1_000_000L) * 100L);

    @Autowired private TeamService teamService;

    @Autowired private TeamMemberService teamMemberService;

    @Autowired private JdbcTemplate jdbcTemplate;

    private final List<Long> memberIds = new ArrayList<>();
    private final List<Long> teamIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (Long teamId : teamIds) {
            // 팀 채팅방이 team을 가리키므로(fk_chat_room_team, #99) 채팅 행을 먼저 지운다
            String teamRooms = "SELECT id FROM chat_room WHERE team_id = ?";
            jdbcTemplate.update(
                    "DELETE FROM chat_message WHERE chat_room_id IN (" + teamRooms + ")", teamId);
            jdbcTemplate.update(
                    "DELETE FROM chat_room_member WHERE chat_room_id IN (" + teamRooms + ")",
                    teamId);
            jdbcTemplate.update("DELETE FROM chat_room WHERE team_id = ?", teamId);
            jdbcTemplate.update("DELETE FROM team_member WHERE team_id = ?", teamId);
            jdbcTemplate.update("DELETE FROM team WHERE id = ?", teamId);
        }
        for (Long memberId : memberIds) {
            jdbcTemplate.update("DELETE FROM member WHERE id = ?", memberId);
        }
    }

    private long createMember() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbcTemplate.update(
                connection -> {
                    PreparedStatement ps =
                            connection.prepareStatement(
                                    "INSERT INTO member (email, nickname) VALUES (?, ?)",
                                    Statement.RETURN_GENERATED_KEYS);
                    ps.setString(1, "team-" + suffix + "@test.local");
                    ps.setString(2, "tm" + suffix);
                    return ps;
                },
                keyHolder);
        long id = keyHolder.getKey().longValue();
        memberIds.add(id);
        return id;
    }

    private Long createTeam(String name, Long leaderId) {
        Long id = teamService.createTeam(POST_ID_SEQ.incrementAndGet(), name, leaderId);
        teamIds.add(id);
        return id;
    }

    private void leave(Long teamId, Long memberId, String leaveType) {
        jdbcTemplate.update(
                "UPDATE team_member SET left_at = NOW(), leave_type = ?"
                        + " WHERE team_id = ? AND member_id = ? AND left_at IS NULL",
                leaveType,
                teamId,
                memberId);
    }

    @Test
    @DisplayName("같은 팀에 addMember가 동시에 들어와도 색 번호가 겹치지 않는다 (AGENTS.md 7)")
    void 같은_팀에_addMember가_동시에_들어와도_색_번호가_겹치지_않는다() throws Exception {
        long leaderId = createMember();
        Long teamId = createTeam("동시성팀", leaderId);
        int threads = 7; // 팀장 1명 + 7명 = 8색 모두 사용
        List<Long> newMemberIds = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            newMemberIds.add(createMember());
        }
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        ConcurrentLinkedQueue<Throwable> errors = new ConcurrentLinkedQueue<>();

        for (long memberId : newMemberIds) {
            executor.submit(
                    () -> {
                        ready.countDown();
                        try {
                            start.await();
                            teamService.addMember(teamId, memberId);
                        } catch (Throwable t) {
                            errors.add(t);
                        } finally {
                            done.countDown();
                        }
                    });
        }
        ready.await();
        start.countDown();
        assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        assertThat(errors).isEmpty();
        List<Integer> colors =
                jdbcTemplate.queryForList(
                        "SELECT color_index FROM team_member WHERE team_id = ? AND left_at IS NULL"
                                + " ORDER BY color_index",
                        Integer.class,
                        teamId);
        assertThat(colors).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
    }

    @Test
    @DisplayName("나간 팀원은 isActiveMember false, hasLeft true")
    void 나간_팀원은_isActiveMember_false_hasLeft_true() {
        long leaderId = createMember();
        long memberId = createMember();
        Long teamId = createTeam("나가기팀", leaderId);
        teamService.addMember(teamId, memberId);

        leave(teamId, memberId, "LEFT");

        assertThat(teamMemberService.isActiveMember(teamId, memberId)).isFalse();
        assertThat(teamMemberService.hasLeft(teamId, memberId)).isTrue();
    }

    @Test
    @DisplayName("강제 퇴장(KICKED)된 팀원도 hasLeft true (PST-006 ⑨)")
    void 강퇴된_팀원도_hasLeft_true() {
        long leaderId = createMember();
        long memberId = createMember();
        Long teamId = createTeam("강퇴팀", leaderId);
        teamService.addMember(teamId, memberId);

        leave(teamId, memberId, "KICKED");

        assertThat(teamMemberService.isActiveMember(teamId, memberId)).isFalse();
        assertThat(teamMemberService.hasLeft(teamId, memberId)).isTrue();
    }

    @Test
    @DisplayName("나갔다가 다시 들어온 팀원은 isActiveMember true, hasLeft true이고 행이 새로 생긴다")
    void 나갔다가_다시_들어온_팀원은_isActiveMember_true_hasLeft_true() {
        long leaderId = createMember();
        long memberId = createMember();
        Long teamId = createTeam("재가입팀", leaderId);
        teamService.addMember(teamId, memberId);
        leave(teamId, memberId, "LEFT");

        teamService.addMember(teamId, memberId);

        assertThat(teamMemberService.isActiveMember(teamId, memberId)).isTrue();
        assertThat(teamMemberService.hasLeft(teamId, memberId)).isTrue();
        List<Map<String, Object>> rows =
                jdbcTemplate.queryForList(
                        "SELECT left_at FROM team_member WHERE team_id = ? AND member_id = ?",
                        teamId,
                        memberId);
        assertThat(rows).hasSize(2);
    }
}
