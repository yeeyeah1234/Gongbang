package com.gongbang.comment.service;

import static org.assertj.core.api.Assertions.*;

import com.gongbang.board.service.BoardPostModerationService;
import com.gongbang.comment.domain.Comment;
import com.gongbang.comment.repository.CommentRepository;
import com.gongbang.global.error.exception.BusinessException;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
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
class CommentModerationMysqlTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManager em;
    @Autowired CommentRepository repository;
    @Autowired CommentModerationService comments;
    @Autowired BoardPostModerationService boards;
    @Autowired com.gongbang.report.service.AdminReportService reports;
    @Autowired com.gongbang.board.service.BoardPostCommandService boardCommands;
    @Autowired CommentCommandService commentCommands;

    @org.springframework.boot.test.mock.mockito.MockBean
    com.gongbang.notification.service.NotificationService notifications;

    @Test
    void boardManagementAndCommentRestorePersistCorrectly() {
        String key = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO member(email,nickname,status,role) VALUES (?,?,'ACTIVE','ADMIN')",
                key + "@test.local",
                "t" + key.substring(0, 8));
        Long actor =
                jdbc.queryForObject(
                        "SELECT id FROM member WHERE email=?", Long.class, key + "@test.local");
        jdbc.update(
                "INSERT INTO board_post(author_id,category,title,content) VALUES (?,'TIP',?,'body')",
                actor,
                key);
        Long board =
                jdbc.queryForObject("SELECT id FROM board_post WHERE title=?", Long.class, key);
        var comment =
                repository.saveAndFlush(Comment.forBoardPost(board, actor, null, "content", false));
        Long id = comment.getId();
        jdbc.update(
                "INSERT INTO report(reporter_id,reported_member_id,target_type,target_id,reason_code) VALUES (?,?,'COMMENT',?,'SPAM')",
                actor,
                actor,
                id);
        Long report =
                jdbc.queryForObject(
                        "SELECT id FROM report WHERE target_type='COMMENT' AND target_id=?",
                        Long.class,
                        id);
        reports.review(
                actor,
                report,
                new com.gongbang.report.service.AdminReportService.Review(
                        "HIDE_COMMENT", "test", null));
        em.flush();
        em.clear();
        var hidden = repository.findById(id).orElseThrow();
        assertThat(hidden.isHiddenByAdmin()).isTrue();
        comments.restoreDirect(actor, id, hidden.getDeletedAt());
        em.flush();
        em.clear();
        assertThat(repository.findById(id).orElseThrow().isDeleted()).isFalse();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_activity WHERE action='COMMENT_RESTORE' AND target_id=?",
                                Long.class,
                                id))
                .isEqualTo(1);
        reports.cancelReview(
                actor,
                report,
                new com.gongbang.report.service.AdminReportService.Review(
                        null, "test cancel", null));
        em.flush();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM report WHERE id=?", String.class, report))
                .isEqualTo("RECEIVED");
        boards.hide(actor, board);
        em.flush();
        assertThat(boards.list(actor, key, 0).getContent())
                .singleElement()
                .satisfies(
                        row -> {
                            assertThat(row.id()).isEqualTo(board);
                            assertThat(row.deletedAt()).isNotNull();
                        });
        assertThat(comments.managedList(actor, board, true)).hasSize(1);
        assertThat(comments.managedList(actor, board, false)).isEmpty();
        var row = boards.list(actor, key, 0).getContent().get(0);
        assertThat(row.hiddenByAdmin()).isTrue();
        boards.restoreDirect(actor, board, row.deletedAt());
        em.flush();
        assertThat(boards.list(actor, key, 0).getContent().get(0).deletedAt()).isNull();
    }

    @Test
    void authorDeletedCommentRemainsDeleted() {
        var c = Comment.forBoardPost(999999L, 999999L, null, "content", false);
        c.delete(LocalDateTime.now());
        assertThatThrownBy(() -> c.restoreModeratedContent(c.getDeletedAt()))
                .isInstanceOf(BusinessException.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void 직접복원후작성자가삭제해도삭제를보존하며신고처리를취소한다(boolean boardTarget) {
        String key = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO member(email,nickname,status,role) VALUES (?,?,'ACTIVE','ADMIN')",
                key + "@test.local",
                "t" + key.substring(0, 8));
        Long actor =
                jdbc.queryForObject(
                        "SELECT id FROM member WHERE email=?", Long.class, key + "@test.local");
        jdbc.update(
                "INSERT INTO board_post(author_id,category,title,content) VALUES (?,'TIP',?,'body')",
                actor,
                key);
        Long board =
                jdbc.queryForObject("SELECT id FROM board_post WHERE title=?", Long.class, key);
        Long target =
                boardTarget
                        ? board
                        : repository
                                .saveAndFlush(
                                        Comment.forBoardPost(board, actor, null, "content", false))
                                .getId();
        String type = boardTarget ? "BOARD_POST" : "COMMENT";
        String table = boardTarget ? "board_post" : "comment";
        jdbc.update(
                "INSERT INTO report(reporter_id,reported_member_id,target_type,target_id,reason_code) VALUES (?,?,?,?,'SPAM')",
                actor,
                actor,
                type,
                target);
        Long report =
                jdbc.queryForObject(
                        "SELECT id FROM report WHERE target_type=? AND target_id=?",
                        Long.class,
                        type,
                        target);
        reports.review(
                actor,
                report,
                new com.gongbang.report.service.AdminReportService.Review(
                        "HIDE_" + type, "test", null));
        em.flush();
        em.clear();
        LocalDateTime hiddenAt =
                jdbc.queryForObject(
                        "SELECT deleted_at FROM " + table + " WHERE id=?",
                        LocalDateTime.class,
                        target);
        if (boardTarget) {
            boards.restoreDirect(actor, target, hiddenAt);
            boardCommands.delete(actor, target);
        } else {
            comments.restoreDirect(actor, target, hiddenAt);
            commentCommands.deleteComment(target, actor);
        }
        em.flush();
        em.clear();
        LocalDateTime deletedAt =
                jdbc.queryForObject(
                        "SELECT deleted_at FROM " + table + " WHERE id=?",
                        LocalDateTime.class,
                        target);
        reports.cancelReview(
                actor,
                report,
                new com.gongbang.report.service.AdminReportService.Review(null, "cancel", null));
        em.flush();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT status FROM report WHERE id=?", String.class, report))
                .isEqualTo("RECEIVED");
        assertThat(
                        jdbc.queryForObject(
                                "SELECT deleted_at FROM " + table + " WHERE id=?",
                                LocalDateTime.class,
                                target))
                .isEqualTo(deletedAt)
                .isNotNull();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT hidden_by_admin FROM " + table + " WHERE id=?",
                                Boolean.class,
                                target))
                .isFalse();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM report_review_cancellation WHERE report_id=?",
                                Integer.class,
                                report))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_activity WHERE action=? AND target_id=?",
                                Integer.class,
                                type + "_RESTORE",
                                target))
                .isEqualTo(1);
    }
}
