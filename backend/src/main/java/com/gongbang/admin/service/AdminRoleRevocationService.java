package com.gongbang.admin.service;

import com.gongbang.admin.domain.AdminRoleRevocation;
import com.gongbang.admin.repository.AdminRoleRevocationRepository;
import com.gongbang.auth.repository.RefreshTokenRepository;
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
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminRoleRevocationService {
    private final AdminRoleRevocationRepository requests;
    private final MemberRepository members;
    private final SeniorAdminAccessService access;
    private final RefreshTokenRepository tokens;
    private final NotificationService notifications;
    private final AdminActivityWriter audit;

    public record Item(
            Long id,
            Long targetId,
            String targetNickname,
            String reason,
            String status,
            int approvals,
            int rejections,
            int requiredApprovals,
            String myVote,
            boolean canVote,
            LocalDateTime createdAt,
            LocalDateTime expiresAt) {}

    @Transactional
    public Item request(Long actor, Long targetId, String reason) {
        requireSenior(actor);
        if (targetId == null
                || actor.equals(targetId)
                || reason == null
                || reason.isBlank()
                || reason.strip().length() > 200) throw invalid("대상 회원과 권한 회수 사유를 확인해 주세요");
        Member target =
                members.findForRoleUpdate(targetId).orElseThrow(() -> invalid("대상 회원을 찾을 수 없어요"));
        if (!eligible(target)) throw invalid("활성 일반관리자만 권한 회수 투표를 요청할 수 있어요");
        for (var old : requests.findByTargetIdAndStatus(targetId, "PENDING")) {
            String status = status(old, target);
            if (status.equals("PENDING")) return item(old, target, actor);
            finish(old, target, status);
        }
        var voters =
                members.findByRoleAndStatus(MemberRole.ADMIN, MemberStatus.ACTIVE).stream()
                        .filter(m -> m.isSeniorAdmin() && !m.isSuspended())
                        .map(Member::getId)
                        .toList();
        if (voters.size() != 5) throw invalid("총관리자 5명의 구성을 확인한 후 요청해 주세요");
        var r =
                requests.save(
                        new AdminRoleRevocation(
                                targetId,
                                target.getAdminRoleVersion(),
                                voters,
                                now(),
                                actor,
                                reason.strip()));
        audit.record(actor, "ADMIN_REVOKE_REQUEST", "MEMBER", targetId, reason.strip());
        for (Long voter : voters)
            notifications.send(
                    voter,
                    NotificationType.ADMIN_ROLE_VOTE,
                    null,
                    "ADMIN_ROLE_VOTE",
                    r.getId(),
                    target.getNickname() + "님의 관리자 권한 회수 투표가 요청됐어요",
                    "/admin/role-revocation-votes?requestId=" + r.getId());
        return item(r, target, actor);
    }

    @Transactional(readOnly = true)
    public Page<Item> list(Long actor, int page) {
        requireSenior(actor);
        if (page < 0 || page > Integer.MAX_VALUE / 20) throw invalid("페이지 번호를 확인해 주세요");
        return requests.findAll(PageRequest.of(page, 20, Sort.by("id").descending()))
                .map(r -> item(r, members.findById(r.getTargetId()).orElse(null), actor));
    }

    @Transactional(readOnly = true)
    public Item get(Long actor, Long id) {
        requireSenior(actor);
        var r = requests.findById(id).orElseThrow(() -> invalid("투표를 찾을 수 없어요"));
        return item(r, members.findById(r.getTargetId()).orElse(null), actor);
    }

    @Transactional
    public Item vote(Long actor, Long id, Boolean approve) {
        requireSenior(actor);
        if (approve == null) throw invalid("찬성 또는 반대를 선택해 주세요");
        Long targetId = requests.targetId(id).orElseThrow(() -> invalid("투표를 찾을 수 없어요"));
        if (actor.equals(targetId)) throw invalid("본인에 대한 투표는 할 수 없어요");
        Member target =
                members.findForRoleUpdate(targetId).orElseThrow(() -> invalid("대상 회원을 찾을 수 없어요"));
        var r = requests.lock(id).orElseThrow(() -> invalid("투표를 찾을 수 없어요"));
        requireSenior(actor);
        if (!r.getVotes().containsKey(actor)) throw invalid("요청 당시 투표 대상자가 아니에요");
        String status = status(r, target);
        if (!status.equals("PENDING")) {
            finish(r, target, status);
            return item(r, target, actor);
        }
        String decision = approve ? "APPROVE" : "REJECT", previous = r.getVotes().get(actor);
        if (!previous.equals("PENDING")) {
            if (!previous.equals(decision)) throw invalid("제출한 표는 변경할 수 없어요");
            return item(r, target, actor);
        }
        r.vote(actor, approve);
        audit.record(
                actor,
                "ADMIN_REVOKE_VOTE",
                "MEMBER",
                targetId,
                "요청 #" + id + (approve ? " 찬성" : " 반대"));
        if (approvals(r) >= 3) {
            target.revokeAdmin();
            tokens.revokeAll(targetId, now());
            finish(r, target, "APPROVED");
            audit.record(actor, "ADMIN_REVOKED", "MEMBER", targetId, r.getReason());
        } else if (count(r, "REJECT") >= 3) finish(r, target, "REJECTED");
        return item(r, target, actor);
    }

    @Transactional
    public void completeExpired(Long id) {
        Long targetId = requests.targetId(id).orElse(null);
        if (targetId == null) return;
        Member target = members.findForRoleUpdate(targetId).orElse(null);
        if (target == null) return;
        var request = requests.lock(id).orElse(null);
        if (request == null) return;
        String status = status(request, target);
        if (!"PENDING".equals(status)) finish(request, target, status);
    }

    // 요청 행 잠금 아래에서 PENDING -> 최종 상태 전환과 알림 저장을 같은 트랜잭션으로 처리한다.
    private void finish(AdminRoleRevocation request, Member target, String status) {
        if (!"PENDING".equals(request.getStatus())) return;
        request.finish(status);
        String result =
                switch (status) {
                    case "APPROVED" -> "승인되어 관리자 권한이 회수됐어요";
                    case "REJECTED" -> "부결되어 관리자 권한을 유지해요";
                    case "EXPIRED" -> "만료되어 관리자 권한을 회수하지 않았어요";
                    default -> "대상 계정의 상태가 바뀌어 종료됐어요";
                };
        for (Long voter : request.getVotes().keySet()) {
            if (!access.isSeniorAdmin(voter)) continue;
            notifications.send(
                    voter,
                    NotificationType.ADMIN_ROLE_VOTE_RESULT,
                    null,
                    "ADMIN_ROLE_VOTE",
                    request.getId(),
                    target.getNickname() + "님의 권한 회수 투표가 " + result,
                    "/admin/role-revocation-votes?requestId=" + request.getId());
        }
        if (!"RESOLVED".equals(status)) {
            notifications.send(
                    target.getId(),
                    NotificationType.ADMIN_ROLE_VOTE_RESULT,
                    null,
                    "ADMIN_ROLE_VOTE",
                    request.getId(),
                    "관리자 권한 회수 투표가 " + result,
                    "/mypage/profile");
        }
    }

    private boolean eligible(Member m) {
        return m != null && m.isActive() && m.isAdmin() && !m.isSeniorAdmin();
    }

    private String status(AdminRoleRevocation r, Member m) {
        if (!r.getStatus().equals("PENDING")) return r.getStatus();
        if (!eligible(m) || m.getAdminRoleVersion() != r.getRoleVersion()) return "RESOLVED";
        return r.getExpiresAt().isAfter(now()) ? "PENDING" : "EXPIRED";
    }

    private long count(AdminRoleRevocation r, String decision) {
        return r.getVotes().values().stream().filter(decision::equals).count();
    }

    private long approvals(AdminRoleRevocation r) {
        return r.getVotes().entrySet().stream()
                .filter(e -> e.getValue().equals("APPROVE") && access.isSeniorAdmin(e.getKey()))
                .count();
    }

    private Item item(AdminRoleRevocation r, Member m, Long actor) {
        String status = status(r, m), mine = r.getVotes().get(actor);
        return new Item(
                r.getId(),
                r.getTargetId(),
                m == null ? "탈퇴한 사용자" : m.getNickname(),
                r.getReason(),
                status,
                (int) (status.equals("APPROVED") ? count(r, "APPROVE") : approvals(r)),
                (int) count(r, "REJECT"),
                3,
                mine,
                status.equals("PENDING")
                        && "PENDING".equals(mine)
                        && !actor.equals(r.getTargetId()),
                r.getCreatedAt(),
                r.getExpiresAt());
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
