package com.gongbang.member.service;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.*;
import com.gongbang.member.repository.MemberRepository;
import com.gongbang.notification.domain.NotificationType;
import com.gongbang.notification.service.NotificationService;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import java.time.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminMemberManagementService {
    private final com.gongbang.admin.service.AdminActivityWriter audit;
    private final MemberRepository members;
    private final AdminMemberService access;
    private final NotificationService notifications;
    private final EntityManager em;
    private final com.gongbang.auth.service.AuthService auth;

    private final SeniorAdminAccessService seniorAccess;

    public record Item(
            Long id,
            String nickname,
            String email,
            MemberRole role,
            MemberStatus status,
            LoginType loginType,
            int loginFailCount,
            LocalDateTime lockedUntil,
            LocalDateTime suspendedUntil,
            int warningCount,
            boolean nicknameChangeRequired,
            String sanctionReason,
            LocalDateTime createdAt,
            LocalDateTime lastLoginAt,
            boolean seniorAdmin,
            boolean canUnsuspendAdmin) {
        static Item of(Member m, boolean canUnsuspendAdmin) {
            return new Item(
                    m.getId(),
                    m.getNickname(),
                    m.getEmail(),
                    m.getRole(),
                    m.getStatus(),
                    m.getLoginType(),
                    m.getLoginFailCount(),
                    m.getLockedUntil(),
                    m.getSuspendedUntil(),
                    m.getWarningCount(),
                    m.isNicknameChangeRequired(),
                    m.getSanctionReason(),
                    m.getCreatedAt(),
                    m.getLastLoginAt(),
                    m.isSeniorAdmin(),
                    canUnsuspendAdmin);
        }
    }

    public record Action(String action, String reason, LocalDateTime until) {}

    public record Administrator(Long id, String nickname, boolean seniorAdmin) {}

    @Transactional(readOnly = true)
    public java.util.List<Administrator> administrators(Long actor) {
        access.requireAdmin(actor);
        if (!seniorAccess.isSeniorAdmin(actor))
            throw new BusinessException(ErrorCode.NOT_ADMIN, "총관리자만 관리자 명단을 볼 수 있어요");
        return members.findByRoleAndStatus(MemberRole.ADMIN, MemberStatus.ACTIVE).stream()
                .sorted(java.util.Comparator.comparing(Member::getId))
                .map(m -> new Administrator(m.getId(), m.getNickname(), m.isSeniorAdmin()))
                .toList();
    }

    @Transactional(readOnly = true)
    public Page<Item> list(Long actor, String keyword, String status, int page) {
        access.requireAdmin(actor);
        if (page < 0 || keyword.length() > 100)
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        var m = QMember.member;
        var where =
                keyword.isBlank()
                        ? m.id.isNotNull()
                        : m.email
                                .containsIgnoreCase(keyword)
                                .or(m.nickname.containsIgnoreCase(keyword));
        if (!status.isBlank()) {
            try {
                where = where.and(m.status.eq(MemberStatus.valueOf(status)));
            } catch (IllegalArgumentException ex) {
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            }
        }
        var q = new JPAQueryFactory(em);
        var rows =
                q.selectFrom(m)
                        .where(where)
                        .orderBy(m.id.desc())
                        .offset((long) page * 20)
                        .limit(20)
                        .fetch();
        Long total = q.select(m.count()).from(m).where(where).fetchOne();
        boolean senior = seniorAccess.isSeniorAdmin(actor);
        return new PageImpl<>(
                rows.stream()
                        .map(member -> Item.of(member, senior && !actor.equals(member.getId())))
                        .toList(),
                PageRequest.of(page, 20),
                total == null ? 0 : total);
    }

    @Transactional
    public Item act(Long actor, Long id, Action request) {
        access.requireAdmin(actor);
        Member m =
                members.findForRoleUpdate(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (!m.isActive()) throw new BusinessException(ErrorCode.INVALID_INPUT, "활성 회원만 처리할 수 있어요");
        boolean senior = seniorAccess.isSeniorAdmin(actor);
        // 공동 승인 여부와 관계없이 관리자 계정은 이용정지 대상에서 제외한다.
        if (m.isAdmin()
                && ("SUSPEND".equals(request.action())
                        || "SUSPEND_PERMANENT".equals(request.action())))
            throw new BusinessException(ErrorCode.NOT_ADMIN, "관리자 계정은 이용정지할 수 없어요");
        if (m.isAdmin() && !(senior && "UNSUSPEND".equals(request.action()) && !actor.equals(id)))
            throw new BusinessException(ErrorCode.NOT_ADMIN, "관리자에게는 제재·권한 변경을 적용할 수 없어요");
        String action = request.action();
        if ("UNLOCK".equals(action)) m.resetLoginFail();
        else if ("GRANT_ADMIN".equals(action))
            throw new BusinessException(ErrorCode.NOT_ADMIN, "관리자 권한은 다른 회원에게 부여할 수 없습니다");
        else {
            if (actor.equals(id))
                throw new BusinessException(ErrorCode.INVALID_INPUT, "자신에게 제재할 수 없어요");
            if (!java.util.Set.of(
                            "WARN", "SUSPEND", "SUSPEND_PERMANENT", "UNSUSPEND", "REQUIRE_NICKNAME")
                    .contains(action == null ? "" : action))
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            String reason = request.reason() == null ? "" : request.reason().strip();
            var now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
            if (reason.isEmpty()
                    || reason.length() > 200
                    || ("SUSPEND".equals(action)
                            && (request.until() == null || !request.until().isAfter(now))))
                throw new BusinessException(ErrorCode.INVALID_INPUT);
            boolean permanent = "SUSPEND_PERMANENT".equals(action);
            if ("REQUIRE_NICKNAME".equals(action) && m.getNickname() != null)
                members.blockNickname(m.getNickname());
            m.moderate(
                    permanent ? "SUSPEND" : action,
                    reason,
                    permanent ? LocalDateTime.of(9999, 12, 31, 23, 59, 59) : request.until(),
                    actor,
                    now);
            if ("SUSPEND".equals(action) || permanent) auth.revokeAllDevices(id);
            boolean nickname = "REQUIRE_NICKNAME".equals(action);
            notifications.send(
                    id,
                    nickname
                            ? NotificationType.NICKNAME_CHANGE_REQUIRED
                            : NotificationType.ACCOUNT_SANCTION,
                    null,
                    "MEMBER",
                    id,
                    (nickname
                                    ? "닉네임 변경이 필요해요: "
                                    : switch (action) {
                                        case "WARN" -> "운영 정책 위반 경고: ";
                                        case "SUSPEND" -> "이용 정지 안내 (" + request.until() + "까지): ";
                                        case "SUSPEND_PERMANENT" -> "무기한 이용 정지 안내: ";
                                        default -> "이용 정지 해제 안내: ";
                                    })
                            + reason,
                    nickname ? "/mypage/nickname" : "/notifications");
        }
        audit.record(
                actor,
                action,
                "MEMBER",
                id,
                request.reason() == null ? null : request.reason().strip());
        return Item.of(m, senior && !actor.equals(id));
    }
}
