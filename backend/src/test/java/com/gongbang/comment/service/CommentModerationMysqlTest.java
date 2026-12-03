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
        comments.hide(actor, id);
        em.flush();
        em.clear();
        var hidden = repository.findById(id).orElseThrow();
        assertThat(hidden.isHiddenByAdmin()).isTrue();
        comments.restoreHidden(actor, id, hidden.getDeletedAt());
        em.flush();
        em.clear();
        assertThat(repository.findById(id).orElseThrow().isDeleted()).isFalse();
        assertThat(
                        jdbc.queryForObject(
                                "SELECT COUNT(*) FROM admin_activity WHERE action='COMMENT_RESTORE' AND target_id=?",
                                Long.class,
                                id))
                .isEqualTo(1);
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
    }

    @Test
    void authorDeletedCommentRemainsDeleted() {
        var c = Comment.forBoardPost(999999L, 999999L, null, "content", false);
        c.delete(LocalDateTime.now());
        assertThatThrownBy(() -> c.restoreModeratedContent(c.getDeletedAt()))
                .isInstanceOf(BusinessException.class);
    }
}
