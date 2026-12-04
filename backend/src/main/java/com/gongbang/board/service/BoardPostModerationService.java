package com.gongbang.board.service;

import com.gongbang.board.repository.BoardPostRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.service.AdminMemberService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** #148: 게시글 신고의 관리자 조회·숨김. 삭제된 원문도 관리자에게만 제공한다. */
@Service
@RequiredArgsConstructor
public class BoardPostModerationService {
    private final com.gongbang.admin.service.AdminActivityWriter audit;
    private final BoardPostRepository repository;
    private final AdminMemberService access;
    private final BoardPostImageService images;

    public record Item(
            Long id,
            Long authorId,
            String title,
            String content,
            LocalDateTime deletedAt,
            LocalDateTime createdAt,
            Boolean hiddenByAdmin) {}

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<Item> list(Long actor, String keyword, int page) {
        access.requireAdmin(actor);
        if (page < 0 || keyword.length() > 100)
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        return repository
                .findByTitleContainingIgnoreCase(
                        keyword,
                        org.springframework.data.domain.PageRequest.of(
                                page,
                                20,
                                org.springframework.data.domain.Sort.by("id").descending()))
                .map(
                        p ->
                                new Item(
                                        p.getId(),
                                        p.getAuthorId(),
                                        p.getTitle(),
                                        p.getContent(),
                                        p.getDeletedAt(),
                                        p.getCreatedAt(),
                                        p.getHiddenByAdmin()));
    }

    public record Media(
            String linkUrl,
            java.util.List<com.gongbang.board.dto.BoardPostDetailResponse.ImageInfo> images) {}

    @Transactional(readOnly = true)
    public Media media(Long actor, Long id) {
        access.requireAdmin(actor);
        var post =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_POST_NOT_FOUND));
        return new Media(post.getLinkUrl(), images.findImages(id));
    }

    @Transactional
    public void restoreDirect(Long actor, Long id, LocalDateTime expectedHiddenAt) {
        access.requireAdmin(actor);
        var post =
                repository
                        .findByIdForUpdate(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_POST_NOT_FOUND));
        if (!Boolean.TRUE.equals(post.getHiddenByAdmin()))
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        restoreHidden(actor, id, expectedHiddenAt);
    }

    public record Target(Long authorId, String title, String content, LocalDateTime deletedAt) {}

    @Transactional(readOnly = true)
    public boolean isAuthorDeleted(Long actor, Long id) {
        access.requireAdmin(actor);
        var post =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_POST_NOT_FOUND));
        return post.isDeleted() && Boolean.FALSE.equals(post.getHiddenByAdmin());
    }

    @Transactional(readOnly = true)
    public java.util.Map<Long, String> reportTitles(Long actor, java.util.Collection<Long> ids) {
        access.requireAdmin(actor);
        if (ids.isEmpty()) return java.util.Map.of();
        return repository.findAllById(ids).stream()
                .collect(
                        java.util.stream.Collectors.toMap(
                                com.gongbang.board.domain.BoardPost::getId,
                                com.gongbang.board.domain.BoardPost::getTitle));
    }

    @Transactional(readOnly = true)
    public Target target(Long actor, Long id) {
        access.requireAdmin(actor);
        var post =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_POST_NOT_FOUND));
        return new Target(
                post.getAuthorId(), post.getTitle(), post.getContent(), post.getDeletedAt());
    }

    @Transactional
    public void hide(Long actor, Long id) {
        access.requireAdmin(actor);
        var post =
                repository
                        .findByIdForUpdate(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.BOARD_POST_NOT_FOUND));
        if (!post.isDeleted()) {
            post.hide(LocalDateTime.now(ZoneId.of("Asia/Seoul")));
            audit.record(actor, "BOARD_POST_HIDE", "BOARD_POST", id, null);
        }
    }

    /** 신고 간 숨김·복원을 대상 행 기준으로 직렬화한다. 호출자 트랜잭션에서 유지한다. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void lockForModeration(Long actor, Long id) {
        access.requireAdmin(actor);
        repository.findByIdForUpdate(id);
    }

    @Transactional
    public void restoreHidden(Long actor, Long id, LocalDateTime expectedHiddenAt) {
        access.requireAdmin(actor);
        var target =
                repository
                        .findByIdForUpdate(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (target == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        target.restoreModeratedContent(expectedHiddenAt);
        audit.record(actor, "BOARD_POST_RESTORE", "BOARD_POST", id, null);
    }

    @Transactional
    public LocalDateTime hideForReview(Long actor, Long id) {
        access.requireAdmin(actor);
        var target =
                repository
                        .findByIdForUpdate(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (target == null) throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        if (target.getDeletedAt() != null) return null;
        hide(actor, id);
        return target.getDeletedAt();
    }
}
