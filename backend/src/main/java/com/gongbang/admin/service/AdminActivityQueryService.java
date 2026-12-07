package com.gongbang.admin.service;

import com.gongbang.admin.repository.AdminActivityRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.service.AdminMemberService;
import com.gongbang.member.service.MemberService;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminActivityQueryService {
    private final AdminActivityRepository repository;
    private final AdminMemberService admins;
    private final MemberService members;
    private final AdminActivityTargetService targets;

    private final com.gongbang.member.service.SeniorAdminAccessService seniorAccess;

    public record Item(
            Long id,
            Long actorId,
            String actorNickname,
            String action,
            String targetType,
            Long targetId,
            String targetLabel,
            String reason,
            LocalDateTime createdAt,
            boolean seniorOnly) {}

    @Transactional(readOnly = true)
    public Page<Item> list(Long actor, String action, int page) {
        admins.requireAdmin(actor);
        if (page < 0 || page > Integer.MAX_VALUE / 20 || action.length() > 40)
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        var pageable =
                PageRequest.of(
                        page, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        var rows =
                repository.findVisible(
                        seniorAccess.isSeniorAdmin(actor),
                        action.isBlank() ? "" : action,
                        pageable);
        var labels = targets.labels(actor, rows.getContent());
        return rows.map(
                r ->
                        new Item(
                                r.getId(),
                                r.getActorId(),
                                members.displayName(r.getActorId()),
                                r.getAction(),
                                r.getTargetType(),
                                r.getTargetId(),
                                labels.get(r.getTargetType() + ":" + r.getTargetId()),
                                r.getReason(),
                                r.getCreatedAt(),
                                r.isSeniorOnly()));
    }

    public AdminActivityTargetService.Detail target(Long actor, Long id) {
        admins.requireAdmin(actor);
        var row =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (row.isSeniorOnly() && !seniorAccess.isSeniorAdmin(actor))
            throw new BusinessException(ErrorCode.RESOURCE_NOT_FOUND);
        return targets.detail(actor, row.getTargetType(), row.getTargetId());
    }
}
