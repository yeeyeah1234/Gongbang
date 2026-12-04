package com.gongbang.comment.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.admin.service.AdminActivityWriter;
import com.gongbang.comment.domain.Comment;
import com.gongbang.comment.repository.CommentRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.service.AdminMemberService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class CommentModerationServiceTest {
    final AdminActivityWriter audit = mock(AdminActivityWriter.class);
    final CommentRepository repository = mock(CommentRepository.class);
    final AdminMemberService access = mock(AdminMemberService.class);
    final EntityManager em = mock(EntityManager.class);
    final CommentModerationService service =
            new CommentModerationService(audit, repository, access, em);
    final LocalDateTime now = LocalDateTime.of(2026, 12, 4, 10, 0);

    @Test
    void hiddenCommentCanBeRestoredAndAudited() {
        var comment = Comment.forBoardPost(8L, 2L, null, "content", false);
        when(em.find(Comment.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(comment);
        service.hide(1L, 7L);
        assertThat(comment.isHiddenByAdmin()).isTrue();
        service.restoreHidden(1L, 7L, comment.getDeletedAt());
        assertThat(comment.isDeleted()).isFalse();
        assertThat(comment.isHiddenByAdmin()).isFalse();
        verify(audit).record(1L, "COMMENT_RESTORE", "COMMENT", 7L, null);
    }

    @Test
    void authorDeletionAndStaleRequestsCannotBeRestored() {
        var comment = Comment.forPost(8L, 2L, null, "content", false);
        when(em.find(Comment.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(comment);
        comment.delete(now);
        assertThatThrownBy(() -> service.restoreHidden(1L, 7L, now))
                .isInstanceOf(BusinessException.class);
        comment.hide(now.plusMinutes(1));
        assertThatThrownBy(() -> service.restoreHidden(1L, 7L, now))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(audit);
    }

    @Test
    void boardListDistinguishesAuthorDeletionAndAdminHide() {
        var deleted = Comment.forBoardPost(8L, 2L, null, "private", false);
        deleted.delete(now);
        var hidden = Comment.forBoardPost(8L, 2L, null, "reviewable", false);
        hidden.hide(now);
        when(repository.findByBoardPostIdOrderByCreatedAtAscIdAsc(8L))
                .thenReturn(List.of(deleted, hidden));
        var rows = service.managedList(1L, 8L, true);
        assertThat(rows.get(0).restorable()).isFalse();
        assertThat(rows.get(0).content()).doesNotContain("private");
        assertThat(rows.get(1).restorable()).isTrue();
        assertThat(rows.get(1).content()).isEqualTo("reviewable");
        verify(repository, never()).findByPostIdOrderByIdAsc(any());
    }

    @Test
    void nonAdminCannotListOrRestore() {
        doThrow(new BusinessException(ErrorCode.NOT_ADMIN)).when(access).requireAdmin(1L);
        assertThatThrownBy(() -> service.managedList(1L, 8L, true))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.restoreHidden(1L, 7L, now))
                .isInstanceOf(BusinessException.class);
        verifyNoInteractions(repository, em, audit);
    }

    @Test
    void unknownLegacyDeletionRequiresReportProvenance() {
        var comment = Comment.forPost(8L, 2L, null, "content", false);
        comment.hide(now);
        org.springframework.test.util.ReflectionTestUtils.setField(comment, "hiddenByAdmin", null);
        when(em.find(Comment.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(comment);
        assertThatThrownBy(() -> service.restoreDirect(1L, 7L, now))
                .isInstanceOf(BusinessException.class);
        service.restoreHidden(1L, 7L, now);
        assertThat(comment.isDeleted()).isFalse();
    }
}
