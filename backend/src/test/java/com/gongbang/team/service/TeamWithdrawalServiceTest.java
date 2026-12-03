package com.gongbang.team.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.invitation.service.InvitationCancelService;
import com.gongbang.member.domain.Member;
import com.gongbang.member.service.MemberLifecycleService;
import com.gongbang.post.service.PostCommandService;
import com.gongbang.team.domain.Team;
import com.gongbang.team.domain.TeamMember;
import com.gongbang.team.domain.TeamRole;
import com.gongbang.team.repository.TeamMemberRepository;
import com.gongbang.team.repository.TeamRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TeamWithdrawalServiceTest {
    @Mock TeamRepository teams;
    @Mock TeamMemberRepository memberships;
    @Mock PostCommandService posts;
    @Mock InvitationCancelService invitations;
    @Mock TeamLeaveService leave;
    @Mock MemberLifecycleService lifecycle;
    @InjectMocks TeamWithdrawalService service;

    private TeamRepository.ActiveTeamMeta meta(long teamId, long postId) {
        return new TeamRepository.ActiveTeamMeta() {
            public Long getId() {
                return teamId;
            }

            public Long getPostId() {
                return postId;
            }
        };
    }

    @Test
    void locksAllPostsInOrderBeforeTeamsAndMember() {
        var member = mock(Member.class);
        var membership = mock(TeamMember.class);
        when(teams.findWithdrawalTeams(7L)).thenReturn(List.of(meta(1, 20)));
        when(posts.findPostIdsForWithdrawal(7L)).thenReturn(List.of(30L, 20L, 10L));
        when(invitations.findPendingPostIdsByInviteeId(7L)).thenReturn(List.of(25L, 10L));
        when(teams.findByIdForUpdate(1L)).thenReturn(Optional.of(mock(Team.class)));
        when(lifecycle.activeForWithdrawal(7L)).thenReturn(member);
        when(memberships.findByTeamIdAndMemberIdAndLeftAtIsNullForUpdate(1L, 7L))
                .thenReturn(Optional.of(membership));
        when(membership.getRole()).thenReturn(TeamRole.MEMBER);

        var plan = service.prepare(7L);

        var order = inOrder(posts, teams, lifecycle);
        order.verify(posts).lockForWithdrawal(10L);
        order.verify(posts).lockForWithdrawal(20L);
        order.verify(posts).lockForWithdrawal(25L);
        order.verify(posts).lockForWithdrawal(30L);
        order.verify(teams).findByIdForUpdate(1L);
        order.verify(lifecycle).activeForWithdrawal(7L);
        assertThat(plan.postIds()).containsExactly(10L, 20L, 25L, 30L);
        assertThat(plan.teamIds()).containsExactly(1L);
    }

    @Test
    void cleansRecruitmentAndInvitationsEvenWithoutTeamMembership() {
        var member = mock(Member.class);
        when(member.getId()).thenReturn(7L);
        when(posts.findPostIdsForWithdrawal(7L)).thenReturn(List.of(30L, 10L));
        when(invitations.findPendingPostIdsByInviteeId(7L)).thenReturn(List.of(25L));
        when(lifecycle.activeForWithdrawal(7L)).thenReturn(member);

        var plan = service.prepare(7L);
        service.leaveAll(plan);

        var order = inOrder(posts, lifecycle, invitations);
        order.verify(posts).lockForWithdrawal(10L);
        order.verify(posts).lockForWithdrawal(25L);
        order.verify(posts).lockForWithdrawal(30L);
        order.verify(lifecycle).activeForWithdrawal(7L);
        order.verify(posts).cleanUpForWithdrawal(eq(7L), eq(List.of(10L, 25L, 30L)), any());
        order.verify(invitations)
                .cancelPendingByInviteeForWithdrawal(eq(7L), eq(List.of(10L, 25L, 30L)), any());
        verifyNoInteractions(leave);
    }

    @Test
    void cancelsPendingInvitationsEvenWithOnlyReceivedInvitations() {
        var member = mock(Member.class);
        when(member.getId()).thenReturn(7L);
        when(invitations.findPendingPostIdsByInviteeId(7L)).thenReturn(List.of(40L, 25L));
        when(lifecycle.activeForWithdrawal(7L)).thenReturn(member);

        var plan = service.prepare(7L);
        service.leaveAll(plan);

        var order = inOrder(posts, lifecycle, invitations);
        order.verify(posts).lockForWithdrawal(25L);
        order.verify(posts).lockForWithdrawal(40L);
        order.verify(lifecycle).activeForWithdrawal(7L);
        order.verify(posts).cleanUpForWithdrawal(eq(7L), eq(List.of(25L, 40L)), any());
        order.verify(invitations)
                .cancelPendingByInviteeForWithdrawal(eq(7L), eq(List.of(25L, 40L)), any());
        verifyNoInteractions(leave);
    }

    @Test
    void leavesTeamsBeforeRecruitmentAndInvitationCleanup() {
        var member = mock(Member.class);
        when(member.getId()).thenReturn(7L);
        service.leaveAll(new TeamWithdrawalService.Plan(member, List.of(1L, 2L), List.of(10L)));
        var order = inOrder(leave, posts, invitations);
        order.verify(leave).leaveTeam(1L, 7L);
        order.verify(leave).leaveTeam(2L, 7L);
        order.verify(posts).cleanUpForWithdrawal(eq(7L), eq(List.of(10L)), any());
        order.verify(invitations)
                .cancelPendingByInviteeForWithdrawal(eq(7L), eq(List.of(10L)), any());
    }

    @Test
    void refusesNewTeamDiscoveredAfterMemberLock() {
        when(teams.findWithdrawalTeams(7L)).thenReturn(List.of(), List.of(meta(1, 20)));
        var exception = assertThrows(BusinessException.class, () -> service.prepare(7L));
        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(exception).hasMessage("참여 팀 또는 모집 정보가 변경됐어요. 다시 탈퇴를 신청해 주세요.");
        verify(posts, never()).cleanUpForWithdrawal(any(), any(), any());
        verify(invitations, never()).cancelPendingByInviteeForWithdrawal(any(), any(), any());
        verifyNoInteractions(leave);
    }
}
