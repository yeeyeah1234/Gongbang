package com.gongbang.admin.service;

import com.gongbang.admin.domain.AdminLoginUnlock;
import com.gongbang.admin.repository.AdminLoginUnlockRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.*;
import com.gongbang.member.repository.MemberRepository;
import com.gongbang.member.service.SeniorAdminAccessService;
import com.gongbang.notification.domain.NotificationType;
import com.gongbang.notification.service.NotificationService;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class AdminLoginUnlockService {
    private final AdminLoginUnlockRepository requests;
    private final MemberRepository members;
    private final SeniorAdminAccessService access;
    private final NotificationService notifications;
    private final AdminActivityWriter audit;
    private static final int REQUIRED_APPROVALS = 3;

    public record Item(
            Long id,
            Long targetId,
            String targetNickname,
            String status,
            int approvals,
            int rejections,
            int requiredApprovals,
            String myVote,
            boolean canVote,
            LocalDateTime createdAt,
            LocalDateTime expiresAt) {}

    /** 로그인 실패를 갱신하는 트랜잭션에서 대상 회원 행을 잠근 뒤 호출한다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void request(Member target) {
        if (!target.isSeniorAdmin()
                || !target.isAdmin()
                || !target.isActive()
                || target.isSuspended()
                || !target.needsExtraVerification()) return;
        if (requests.existsByTargetIdAndRestrictionVersion(
                target.getId(), target.getLoginRestrictionVersion())) return;
        var voters =
                members.findByRoleAndStatus(MemberRole.ADMIN, MemberStatus.ACTIVE).stream()
                        .filter(
                                m ->
                                        m.isSeniorAdmin()
                                                && !m.isSuspended()
                                                && !m.getId().equals(target.getId()))
                        .map(Member::getId)
                        .toList();
        var request =
                requests.save(
                        new AdminLoginUnlock(
                                target.getId(),
                                target.getLoginRestrictionVersion(),
                                voters,
                                now()));
        for (Long voter : voters)
            notifications.send(
                    voter,
                    NotificationType.ADMIN_LOGIN_UNLOCK,
                    null,
                    "LOGIN_UNLOCK",
                    request.getId(),
                    target.getNickname() + "님의 로그인 제한 해제 투표가 요청됐어요",
                    "/admin/login-unlock-votes?requestId=" + request.getId());
        audit.record(
                target.getId(),
                "LOGIN_UNLOCK_REQUEST",
                "MEMBER",
                target.getId(),
                "로그인 5회 실패: 해제 투표 요청");
    }

    @Transactional(readOnly = true)
    public Page<Item> list(Long actor, int page) {
        requireSenior(actor);
        if (page < 0 || page > Integer.MAX_VALUE / 20) throw invalid("페이지 번호를 확인해 주세요");
        return requests.findAll(PageRequest.of(page, 20, Sort.by("id").descending()))
                .map(r -> item(r, members.findById(r.getTargetId()).orElse(null), actor));
    }

    @Transactional
    public Item vote(Long actor, Long id, Boolean approve) {
        requireSenior(actor);
        if (approve == null) throw invalid("찬성 또는 반대를 선택해 주세요");
        Long targetId =
                requests.targetId(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        if (actor.equals(targetId)) throw invalid("본인의 로그인 해제에는 투표할 수 없어요");
        // 모든 경로에서 회원 → 요청 순서. 다른 요청의 실행·로그인 성공·비밀번호 변경과 직렬화한다.
        Member target =
                members.findForRoleUpdate(targetId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        var request =
                requests.lock(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        requireSenior(actor);
        if (!request.getVotes().containsKey(actor))
            throw new BusinessException(ErrorCode.NOT_ADMIN);
        String status = effectiveStatus(request, target);
        if (!"PENDING".equals(status)) {
            request.finish(status);
            return item(request, target, actor);
        }
        String previous = request.getVotes().get(actor);
        String decision = approve ? "APPROVE" : "REJECT";
        if (!"PENDING".equals(previous)) {
            if (!previous.equals(decision)) throw invalid("이미 제출한 투표는 변경할 수 없어요");
            return item(request, target, actor);
        }
        request.vote(actor, approve);
        audit.record(
                actor,
                "LOGIN_UNLOCK_VOTE",
                "MEMBER",
                targetId,
                "요청 #" + id + (approve ? " 찬성" : " 반대"));
        long approvals = approvalCount(request);
        long rejections = count(request, "REJECT");
        if (approvals >= REQUIRED_APPROVALS) {
            target.resetLoginFail();
            request.finish("APPROVED");
            audit.record(
                    actor,
                    "LOGIN_UNLOCK_APPROVED",
                    "MEMBER",
                    targetId,
                    "요청 #" + id + ": 총관리자 3명 승인");
        } else if (rejections >= 2) {
            request.finish("REJECTED");
        }
        return item(request, target, actor);
    }

    @Transactional(readOnly = true)
    public Item get(Long actor, Long id) {
        requireSenior(actor);
        var r =
                requests.findById(id)
                        .orElseThrow(() -> new BusinessException(ErrorCode.RESOURCE_NOT_FOUND));
        return item(r, members.findById(r.getTargetId()).orElse(null), actor);
    }

    private Item item(AdminLoginUnlock r, Member target, Long actor) {
        String status = effectiveStatus(r, target);
        String mine = r.getVotes().get(actor);
        return new Item(
                r.getId(),
                r.getTargetId(),
                target == null ? "탈퇴한 사용자" : target.getNickname(),
                status,
                (int) ("APPROVED".equals(status) ? count(r, "APPROVE") : approvalCount(r)),
                (int) count(r, "REJECT"),
                REQUIRED_APPROVALS,
                mine,
                !actor.equals(r.getTargetId())
                        && "PENDING".equals(status)
                        && "PENDING".equals(mine),
                r.getCreatedAt(),
                r.getExpiresAt());
    }

    private String effectiveStatus(AdminLoginUnlock r, Member target) {
        if (!"PENDING".equals(r.getStatus())) return r.getStatus();
        if (target == null
                || !target.isActive()
                || !target.isAdmin()
                || !target.isSeniorAdmin()
                || target.isSuspended()
                || target.getLoginRestrictionVersion() != r.getRestrictionVersion()
                || target.getLoginFailCount() < 5) return "RESOLVED";
        if (!r.getExpiresAt().isAfter(now())) return "EXPIRED";
        return "PENDING";
    }

    private long approvalCount(AdminLoginUnlock r) {
        return r.getVotes().entrySet().stream()
                .filter(e -> "APPROVE".equals(e.getValue()))
                .filter(e -> access.isSeniorAdmin(e.getKey()))
                .count();
    }

    private long count(AdminLoginUnlock r, String value) {
        return r.getVotes().values().stream().filter(value::equals).count();
    }

    private void requireSenior(Long actor) {
        if (!access.isSeniorAdmin(actor))
            throw new BusinessException(ErrorCode.NOT_ADMIN, "총관리자만 사용할 수 있어요");
    }

    private BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_INPUT, message);
    }

    private LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Seoul"));
    }
}
