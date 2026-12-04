package com.gongbang.comment.service;

import com.gongbang.comment.domain.Comment;
import com.gongbang.comment.repository.CommentRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.service.AdminMemberService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.*;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CommentModerationService {
    private final com.gongbang.admin.service.AdminActivityWriter audit;
    private final CommentRepository repository;
    private final AdminMemberService access;
    private final EntityManager em;

    public record Item(
            Long id, Long postId, Long authorId, String content, LocalDateTime deletedAt) {}

    @Transactional(readOnly = true)
    public boolean isAuthorDeleted(Long actor, Long id) {
        access.requireAdmin(actor);
        var comment =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return comment.isDeleted() && Boolean.FALSE.equals(comment.getHiddenByAdmin());
    }

    @Transactional(readOnly = true)
    public Long reportAuthor(Long id) {
        return repository
                .findById(id)
                .filter(c -> c.getDeletedAt() == null)
                .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND))
                .getAuthorId();
    }

    @Transactional(readOnly = true)
    public Item target(Long actor, Long id) {
        access.requireAdmin(actor);
        Comment c =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return new Item(
                c.getId(), c.getPostId(), c.getAuthorId(), c.getContent(), c.getDeletedAt());
    }

    @Transactional
    public void hide(Long actor, Long id) {
        access.requireAdmin(actor);
        Comment c = em.find(Comment.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (c == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if (c.getDeletedAt() == null) {
            c.hide(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
            audit.record(actor, "COMMENT_HIDE", "COMMENT", id, null);
        }
    }

    @Transactional(readOnly = true)
    public List<Item> list(Long postId) {
        return repository.findByPostIdOrderByIdAsc(postId).stream()
                .map(
                        c ->
                                new Item(
                                        c.getId(),
                                        c.getPostId(),
                                        c.getAuthorId(),
                                        c.visibleContent(),
                                        c.getDeletedAt()))
                .toList();
    }

    public record ManagedItem(
            Long id,
            Long authorId,
            String content,
            LocalDateTime deletedAt,
            boolean restorable,
            Boolean hiddenByAdmin) {}

    @Transactional(readOnly = true)
    public List<ManagedItem> managedList(Long actor, Long id, boolean board) {
        access.requireAdmin(actor);
        var rows =
                board
                        ? repository.findByBoardPostIdOrderByCreatedAtAscIdAsc(id)
                        : repository.findByPostIdOrderByIdAsc(id);
        return rows.stream()
                .map(
                        c ->
                                new ManagedItem(
                                        c.getId(),
                                        c.getAuthorId(),
                                        c.getDeletedAt() == null || c.isHiddenByAdmin()
                                                ? c.getContent()
                                                : c.getHiddenByAdmin() == null
                                                        ? "삭제·숨김 사유를 확인할 수 없는 댓글입니다."
                                                        : "작성자가 삭제한 댓글입니다.",
                                        c.getDeletedAt(),
                                        c.isHiddenByAdmin(),
                                        c.getHiddenByAdmin()))
                .toList();
    }

    /** 신고 간 숨김·복원을 대상 행 기준으로 직렬화한다. 호출자 트랜잭션에서 유지한다. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockForModeration(Long actor, Long id) {
        access.requireAdmin(actor);
        em.find(Comment.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    @Transactional
    public void restoreDirect(Long actor, Long id, LocalDateTime expectedHiddenAt) {
        access.requireAdmin(actor);
        var target = em.find(Comment.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (target == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if (!target.isHiddenByAdmin()) throw new BusinessException(ErrorCode.INVALID_INPUT);
        restoreHidden(actor, id, expectedHiddenAt);
    }

    @Transactional
    public void restoreHidden(Long actor, Long id, LocalDateTime expectedHiddenAt) {
        access.requireAdmin(actor);
        var target = em.find(Comment.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (target == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        target.restoreModeratedContent(expectedHiddenAt);
        audit.record(actor, "COMMENT_RESTORE", "COMMENT", id, null);
    }

    @Transactional
    public LocalDateTime hideForReview(Long actor, Long id) {
        access.requireAdmin(actor);
        var target = em.find(Comment.class, id, LockModeType.PESSIMISTIC_WRITE);
        if (target == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if (target.getDeletedAt() != null) return null;
        hide(actor, id);
        return target.getDeletedAt();
    }
}
