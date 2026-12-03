package com.gongbang.invitation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.invitation.domain.InvitationStatus;
import com.gongbang.invitation.domain.TeamInvitation;
import com.gongbang.invitation.repository.TeamInvitationRepository;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InvitationCancelServiceTest {

    @Mock private TeamInvitationRepository teamInvitationRepository;
    @InjectMocks private InvitationCancelService cancelService;

    @Test
    @DisplayName("탈퇴 때 먼저 잠글 받은 대기 초대의 모집글 ID를 조회하고 null 회원이면 빈 목록을 돌려준다")
    void 받은_대기초대_모집글ID_조회() {
        given(
                        teamInvitationRepository.findPostIdsByInviteeIdAndStatus(
                                7L, InvitationStatus.PENDING))
                .willReturn(List.of(30L, 10L));

        assertThat(cancelService.findPendingPostIdsByInviteeId(7L)).containsExactly(30L, 10L);
        assertThat(cancelService.findPendingPostIdsByInviteeId(null)).isEmpty();
    }

    @Test
    @DisplayName("회원 탈퇴 시 받은 대기 초대를 CANCELED로 바꾸고 취소된 모집글 ID 목록을 돌려준다")
    void 회원탈퇴_받은_대기초대_일괄취소() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 2, 19, 0);
        TeamInvitation first = TeamInvitation.create(10L, 1L, 7L, now.minusHours(2));
        TeamInvitation second = TeamInvitation.create(20L, 2L, 7L, now.minusHours(1));

        given(
                        teamInvitationRepository.findPostIdsByInviteeIdAndStatus(
                                7L, InvitationStatus.PENDING))
                .willReturn(List.of(10L, 20L));
        given(
                        teamInvitationRepository.findByInviteeIdAndStatusForUpdate(
                                7L, InvitationStatus.PENDING))
                .willReturn(List.of(first, second));

        List<Long> canceledPostIds =
                cancelService.cancelPendingByInviteeForWithdrawal(7L, List.of(10L, 20L, 30L), now);

        assertThat(canceledPostIds).containsExactly(10L, 20L);
        assertThat(first.getStatus()).isEqualTo(InvitationStatus.CANCELED);
        assertThat(first.getRespondedAt()).isEqualTo(now);
        assertThat(second.getStatus()).isEqualTo(InvitationStatus.CANCELED);
        assertThat(second.getRespondedAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("회원 탈퇴 중 잠그지 않은 모집글의 대기 초대가 발견되면 잠금 없이 INVALID_INPUT으로 되돌린다")
    void 회원탈퇴_미잠금_모집글_초대발견시_예외() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 2, 19, 0);
        given(
                        teamInvitationRepository.findPostIdsByInviteeIdAndStatus(
                                7L, InvitationStatus.PENDING))
                .willReturn(List.of(10L, 99L));

        BusinessException exception =
                assertThrows(
                        BusinessException.class,
                        () ->
                                cancelService.cancelPendingByInviteeForWithdrawal(
                                        7L, List.of(10L), now));

        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(exception.getMessage()).isEqualTo("참여 팀 또는 모집 정보가 변경됐어요. 다시 탈퇴를 신청해 주세요.");
        verify(teamInvitationRepository, never())
                .findByInviteeIdAndStatusForUpdate(7L, InvitationStatus.PENDING);
    }

    @Test
    @DisplayName("회원 탈퇴 시 받은 대기 초대가 없거나 회원이 null이면 빈 목록을 돌려준다")
    void 회원탈퇴_받은_대기초대_없으면_빈목록() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 2, 19, 0);
        given(
                        teamInvitationRepository.findPostIdsByInviteeIdAndStatus(
                                7L, InvitationStatus.PENDING))
                .willReturn(List.of());

        assertThat(cancelService.cancelPendingByInviteeForWithdrawal(7L, List.of(), now)).isEmpty();
        assertThat(cancelService.cancelPendingByInviteeForWithdrawal(null, List.of(10L), now))
                .isEmpty();
        verify(teamInvitationRepository, never())
                .findByInviteeIdAndStatusForUpdate(7L, InvitationStatus.PENDING);
    }

    @Test
    @DisplayName("대기 중인 초대만 CANCELED로 바꾸고 취소된 대상자 ID 목록을 돌려주며, 반복 호출해도 안전하다")
    void 대기초대_일괄취소_및_멱등성() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 26, 19, 0);
        TeamInvitation first = TeamInvitation.create(10L, 1L, 2L, now.minusHours(1));
        TeamInvitation second = TeamInvitation.create(10L, 1L, 3L, now.minusMinutes(30));

        given(
                        teamInvitationRepository.findByPostIdAndStatusForUpdate(
                                10L, InvitationStatus.PENDING))
                .willReturn(List.of(first, second))
                .willReturn(List.of());

        List<Long> canceledFirst = cancelService.cancelPendingByPostId(10L, now);
        assertThat(canceledFirst).containsExactly(2L, 3L);
        assertThat(first.getStatus()).isEqualTo(InvitationStatus.CANCELED);
        assertThat(first.getRespondedAt()).isEqualTo(now);
        assertThat(second.getStatus()).isEqualTo(InvitationStatus.CANCELED);

        List<Long> canceledSecond = cancelService.cancelPendingByPostId(10L, now.plusMinutes(1));
        assertThat(canceledSecond).isEmpty();
        verify(teamInvitationRepository, org.mockito.Mockito.times(2))
                .findByPostIdAndStatusForUpdate(10L, InvitationStatus.PENDING);
    }

    @Test
    @DisplayName("postId가 null이면 DB를 조회하지 않고 빈 목록을 돌려준다")
    void postId_null이면_빈목록() {
        assertThat(cancelService.cancelPendingByPostId(null, LocalDateTime.now())).isEmpty();
        org.mockito.Mockito.verifyNoInteractions(teamInvitationRepository);
    }
}
