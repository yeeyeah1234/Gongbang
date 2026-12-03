package com.gongbang.invitation.service;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.invitation.domain.InvitationStatus;
import com.gongbang.invitation.domain.TeamInvitation;
import com.gongbang.invitation.repository.TeamInvitationRepository;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 모집글 삭제(PST-004 ④)·관리자 숨김(AdminPostService)·모집완료(REC-006)·회원 탈퇴(MY-11) 시 대기 중인 팀 초대를 일괄 취소하는 전용
 * 서비스.
 *
 * <p>`PostCommandService → InvitationCommandService → TeamJoinService → PostCommandService` 순환 참조를
 * 막기 위해 {@link TeamInvitationRepository}만 의존한다.
 */
@Service
@RequiredArgsConstructor
public class InvitationCancelService {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private final TeamInvitationRepository teamInvitationRepository;

    /** MY-11: 이 회원이 받은 대기 초대의 모집글 ID (탈퇴 때 먼저 잠글 모집글 목록). */
    @Transactional(readOnly = true)
    public List<Long> findPendingPostIdsByInviteeId(Long inviteeId) {
        if (inviteeId == null) {
            return List.of();
        }
        return teamInvitationRepository.findPostIdsByInviteeIdAndStatus(
                inviteeId, InvitationStatus.PENDING);
    }

    /**
     * MY-11: 탈퇴 회원이 받은 대기(`PENDING`) 초대를 모두 `CANCELED`로 바꾸고 취소된 초대의 모집글 ID 목록을 돌려준다.
     *
     * <p>탈퇴 트랜잭션(READ COMMITTED) 안에서 해당 모집글과 회원 행을 잠근 뒤 부른다. 모집글을 잠근 뒤 회원을 잠그기 전까지 새 초대가 들어왔으면 그
     * 모집글은 잠겨 있지 않으므로 {@link ErrorCode#INVALID_INPUT}으로 전체를 되돌려 다시 신청하게 한다.
     *
     * @param lockedPostIds 부르는 쪽이 이미 잠근 모집글 ID
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Long> cancelPendingByInviteeForWithdrawal(
            Long inviteeId, Collection<Long> lockedPostIds, LocalDateTime now) {
        if (inviteeId == null) {
            return List.of();
        }
        List<Long> currentPendingPostIds = findPendingPostIdsByInviteeId(inviteeId);
        if (currentPendingPostIds.isEmpty()) {
            return List.of();
        }
        if (lockedPostIds == null || !lockedPostIds.containsAll(currentPendingPostIds)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "참여 팀 또는 모집 정보가 변경됐어요. 다시 탈퇴를 신청해 주세요.");
        }
        LocalDateTime canceledAt = now != null ? now : LocalDateTime.now(KST);
        List<TeamInvitation> pending =
                teamInvitationRepository.findByInviteeIdAndStatusForUpdate(
                        inviteeId, InvitationStatus.PENDING);
        for (TeamInvitation invitation : pending) {
            invitation.cancel(canceledAt);
        }
        return pending.stream().map(TeamInvitation::getPostId).toList();
    }

    /**
     * 해당 모집글의 대기(`PENDING`) 초대를 모두 `CANCELED`로 바꾸고 취소된 초대 대상자(`inviteeId`) 목록을 돌려준다.
     *
     * <p>대기 초대가 없거나 이미 취소된 상태에서 반복 호출해도 안전(멱등)하며, 부르는 쪽 트랜잭션에 참여한다.
     */
    @Transactional
    public List<Long> cancelPendingByPostId(Long postId, LocalDateTime now) {
        if (postId == null) {
            return List.of();
        }
        LocalDateTime canceledAt = now != null ? now : LocalDateTime.now(KST);
        List<TeamInvitation> pending =
                teamInvitationRepository.findByPostIdAndStatusForUpdate(
                        postId, InvitationStatus.PENDING);
        for (TeamInvitation invitation : pending) {
            invitation.cancel(canceledAt);
        }
        return pending.stream().map(TeamInvitation::getInviteeId).toList();
    }
}
