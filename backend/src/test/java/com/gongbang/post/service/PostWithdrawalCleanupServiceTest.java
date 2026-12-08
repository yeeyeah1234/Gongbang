package com.gongbang.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.gongbang.application.service.ApplicationCloseService;
import com.gongbang.contest.service.ContestDetailService;
import com.gongbang.contest.service.ContestQueryService;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.invitation.service.InvitationCancelService;
import com.gongbang.post.domain.PostStatus;
import com.gongbang.post.domain.RecruitPost;
import com.gongbang.post.repository.RecruitPostRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/** MY-11 회원 탈퇴 때의 모집글·지원 정리 (PostCommandService.findPostIdsForWithdrawal·cleanUpForWithdrawal). */
@ExtendWith(MockitoExtension.class)
class PostWithdrawalCleanupServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 1, 20, 0);
    private static final Long MEMBER_ID = 7L;
    private static final Long MY_POST_ID = 30L;

    @Mock private RecruitPostRepository recruitPostRepository;
    @Mock private ContestDetailService contestDetailService;
    @Mock private ContestQueryService contestQueryService;
    @Mock private PostDetailService postDetailService;
    @Mock private ApplicationCloseService applicationCloseService;
    @Mock private InvitationCancelService invitationCancelService;
    @Mock private RecruitNotifier recruitNotifier;
    @Mock private ApplicationEventPublisher eventPublisher;

    private PostCommandService postCommandService;

    @BeforeEach
    void setUp() {
        postCommandService =
                new PostCommandService(
                        recruitPostRepository,
                        contestDetailService,
                        contestQueryService,
                        postDetailService,
                        applicationCloseService,
                        invitationCancelService,
                        recruitNotifier,
                        eventPublisher,
                        new com.gongbang.post.service.PostManagerService(
                                org.mockito.Mockito.mock(
                                        com.gongbang.team.service.TeamService.class),
                                org.mockito.Mockito.mock(
                                        com.gongbang.team.service.TeamMemberService.class)));
        given(recruitPostRepository.findIdsByAuthorIdAndStatus(MEMBER_ID, PostStatus.RECRUITING))
                .willReturn(List.of(MY_POST_ID));
    }

    @Test
    @DisplayName("정리할 글은 작성한 모집중 글과 대기 지원이 있는 글이며, 겹치지 않게 ID 순서다")
    void 정리할_글_ID() {
        given(applicationCloseService.findPendingPostIds(MEMBER_ID))
                .willReturn(List.of(40L, 12L, MY_POST_ID));

        assertThat(postCommandService.findPostIdsForWithdrawal(MEMBER_ID))
                .containsExactly(12L, MY_POST_ID, 40L);
    }

    @Test
    @DisplayName("대기 지원은 지우고, 작성한 모집중 글은 모집완료로 닫아 대기 지원 거절·알림, 대기 초대 취소를 한다")
    void 지원을_지우고_글을_닫는다() {
        LocalDate start = NOW.toLocalDate();
        RecruitPost post =
                RecruitPost.withContest(
                        MEMBER_ID, 3L, "제목", "내용", 4, start, start.plusDays(7), null);
        ReflectionTestUtils.setField(post, "id", MY_POST_ID);
        given(applicationCloseService.findPendingPostIds(MEMBER_ID)).willReturn(List.of(12L));
        given(recruitPostRepository.findByIdForUpdate(MY_POST_ID)).willReturn(Optional.of(post));
        given(applicationCloseService.autoRejectPendingApplications(MY_POST_ID, NOW))
                .willReturn(List.of(21L));

        postCommandService.cleanUpForWithdrawal(MEMBER_ID, List.of(12L, MY_POST_ID), NOW);

        verify(applicationCloseService).deletePendingByApplicant(MEMBER_ID);
        assertThat(post.getStatus()).isEqualTo(PostStatus.COMPLETED);
        assertThat(post.getCompletedAt()).isEqualTo(NOW);
        verify(recruitNotifier).rejected(post, 21L, null);
        verify(invitationCancelService).cancelPendingByPostId(MY_POST_ID, NOW);
    }

    @Test
    @DisplayName("잠근 뒤에 정리할 글이 늘었으면 아무것도 바꾸지 않고 400")
    void 잠그지_않은_글이_있으면_400() {
        given(applicationCloseService.findPendingPostIds(MEMBER_ID)).willReturn(List.of(12L, 99L));

        BusinessException error =
                assertThrows(
                        BusinessException.class,
                        () ->
                                postCommandService.cleanUpForWithdrawal(
                                        MEMBER_ID, List.of(12L, MY_POST_ID), NOW));

        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT);
        assertThat(error.getMessage()).isEqualTo("참여 팀 또는 모집 정보가 변경됐어요. 다시 탈퇴를 신청해 주세요.");
        verify(applicationCloseService, never()).deletePendingByApplicant(any());
        verify(recruitPostRepository, never()).findByIdForUpdate(any());
    }
}
