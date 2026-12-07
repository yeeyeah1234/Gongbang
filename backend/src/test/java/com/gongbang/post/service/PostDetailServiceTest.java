package com.gongbang.post.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.gongbang.application.domain.ApplicationStatus;
import com.gongbang.application.dto.MyApplication;
import com.gongbang.application.service.ApplicationQueryService;
import com.gongbang.contest.dto.ContestSummary;
import com.gongbang.contest.service.ContestLookupService;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.Member;
import com.gongbang.member.service.MemberService;
import com.gongbang.post.domain.ExternalContest;
import com.gongbang.post.domain.MyStatus;
import com.gongbang.post.domain.RecruitPost;
import com.gongbang.post.dto.PostDetailResponse;
import com.gongbang.post.dto.PostImageResponse;
import com.gongbang.post.repository.RecruitPostRepository;
import com.gongbang.post.service.PostMembershipService.Membership;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class PostDetailServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 13, 15, 0);
    private static final LocalDate DEADLINE = LocalDate.of(2026, 11, 23);
    private static final Long POST_ID = 10L;
    private static final Long AUTHOR_ID = 7L;
    private static final Long VIEWER_ID = 20L;

    @Mock private RecruitPostRepository recruitPostRepository;
    @Mock private ContestLookupService contestLookupService;
    @Mock private ApplicationQueryService applicationQueryService;
    @Mock private PostMembershipService postMembershipService;
    @Mock private MemberService memberService;
    @Mock private PostImageService postImageService;

    private PostDetailService postDetailService;

    @BeforeEach
    void setUp() {
        postDetailService =
                new PostDetailService(
                        recruitPostRepository,
                        contestLookupService,
                        applicationQueryService,
                        postMembershipService,
                        memberService,
                        postImageService,
                        new com.gongbang.post.service.PostManagerService(
                                org.mockito.Mockito.mock(
                                        com.gongbang.team.service.TeamService.class),
                                org.mockito.Mockito.mock(
                                        com.gongbang.team.service.TeamMemberService.class)));
        // 기본은 올린 사진 없음 (PST-007, 사진이 있는 경우는 각 테스트에서 바꾼다)
        lenient().when(postImageService.findImages(anyLong())).thenReturn(List.of());
        // 기본은 팀과 관계없는 회원 (팀원·나간 팀원 경우는 각 테스트에서 바꾼다)
        lenient()
                .when(postMembershipService.membership(anyLong(), anyLong()))
                .thenReturn(Membership.NONE);
        // 작성자 정보를 보지 않는 테스트용 기본값: 탈퇴한 작성자
        lenient().when(memberService.findActiveMember(anyLong())).thenReturn(Optional.empty());
        lenient().when(memberService.displayName(anyLong())).thenReturn("탈퇴한 사용자");
    }

    @Test
    @DisplayName("작성자 닉네임과 프로필 사진을 담는다 (INT-002 ①)")
    void 작성자_닉네임과_사진을_담는다() {
        givenContestPost(5);
        Member author = Member.createEmailMember("a@test.local", "hash", "김팀장");
        ReflectionTestUtils.setField(author, "profileImageUrl", "https://img.test/a.png");
        given(memberService.findActiveMember(AUTHOR_ID)).willReturn(Optional.of(author));

        PostDetailResponse response = postDetailService.getPost(POST_ID, null, NOW);

        assertThat(response.author().memberId()).isEqualTo(AUTHOR_ID);
        assertThat(response.author().nickname()).isEqualTo("김팀장");
        assertThat(response.author().profileImageUrl()).isEqualTo("https://img.test/a.png");
    }

    @Test
    @DisplayName("탈퇴한 작성자는 「탈퇴한 사용자」, 사진 없음 (MY-11)")
    void 탈퇴한_작성자는_탈퇴한_사용자() {
        givenContestPost(5);

        PostDetailResponse response = postDetailService.getPost(POST_ID, null, NOW);

        assertThat(response.author().nickname()).isEqualTo("탈퇴한 사용자");
        assertThat(response.author().profileImageUrl()).isNull();
    }

    private void givenViewedBefore(Long viewerId) {
        given(recruitPostRepository.touchStaleView(POST_ID, viewerId, NOW, NOW.minusHours(24)))
                .willReturn(0);
        given(recruitPostRepository.insertViewIfAbsent(POST_ID, viewerId, NOW)).willReturn(0);
    }

    @Test
    @DisplayName("대기 중인 지원이 있는 회원은 myStatus PENDING과 그 지원 ID를 받는다 (지원 취소용)")
    void 대기_지원자는_PENDING과_지원_ID() {
        givenContestPost(5);
        givenViewedBefore(VIEWER_ID);
        given(applicationQueryService.findMyApplication(POST_ID, VIEWER_ID))
                .willReturn(Optional.of(new MyApplication(55L, ApplicationStatus.PENDING)));

        PostDetailResponse response = postDetailService.getPost(POST_ID, VIEWER_ID, NOW);

        assertThat(response.myStatus()).isEqualTo(MyStatus.PENDING);
        assertThat(response.myApplicationId()).isEqualTo(55L);
    }

    @Test
    @DisplayName("거절된 회원은 myStatus REJECTED")
    void 거절된_지원자는_REJECTED() {
        givenContestPost(5);
        givenViewedBefore(VIEWER_ID);
        given(applicationQueryService.findMyApplication(POST_ID, VIEWER_ID))
                .willReturn(Optional.of(new MyApplication(56L, ApplicationStatus.REJECTED)));

        assertThat(postDetailService.getPost(POST_ID, VIEWER_ID, NOW).myStatus())
                .isEqualTo(MyStatus.REJECTED);
    }

    @Test
    @DisplayName("현재 팀원은 myStatus ACCEPTED (⑤). 지원 기록 없이 초대로 들어온 회원도 같다")
    void 현재_팀원은_ACCEPTED() {
        givenContestPost(5);
        givenViewedBefore(VIEWER_ID);
        given(postMembershipService.membership(POST_ID, VIEWER_ID)).willReturn(Membership.ACTIVE);
        given(applicationQueryService.findMyApplication(POST_ID, VIEWER_ID))
                .willReturn(Optional.empty());

        assertThat(postDetailService.getPost(POST_ID, VIEWER_ID, NOW).myStatus())
                .isEqualTo(MyStatus.ACCEPTED);
    }

    @Test
    @DisplayName("수락된 지원이 있어도 팀에서 나갔으면(강제 퇴장 포함) myStatus LEFT (⑨)")
    void 나간_팀원은_LEFT() {
        givenContestPost(5);
        givenViewedBefore(VIEWER_ID);
        given(postMembershipService.membership(POST_ID, VIEWER_ID)).willReturn(Membership.LEFT);
        given(applicationQueryService.findMyApplication(POST_ID, VIEWER_ID))
                .willReturn(Optional.of(new MyApplication(57L, ApplicationStatus.ACCEPTED)));

        assertThat(postDetailService.getPost(POST_ID, VIEWER_ID, NOW).myStatus())
                .isEqualTo(MyStatus.LEFT);
    }

    @Test
    @DisplayName("거절된 뒤 초대로 들어온 회원은 지원 상태보다 팀원 여부가 앞서 ACCEPTED")
    void 거절_뒤_초대로_들어오면_ACCEPTED() {
        givenContestPost(5);
        givenViewedBefore(VIEWER_ID);
        given(postMembershipService.membership(POST_ID, VIEWER_ID)).willReturn(Membership.ACTIVE);
        given(applicationQueryService.findMyApplication(POST_ID, VIEWER_ID))
                .willReturn(Optional.of(new MyApplication(56L, ApplicationStatus.REJECTED)));

        assertThat(postDetailService.getPost(POST_ID, VIEWER_ID, NOW).myStatus())
                .isEqualTo(MyStatus.ACCEPTED);
    }

    @Test
    @DisplayName("작성자는 팀원 여부를 보지 않고 AUTHOR")
    void 작성자는_팀원_여부를_보지_않는다() {
        givenContestPost(5);
        givenViewedBefore(AUTHOR_ID);

        assertThat(postDetailService.getPost(POST_ID, AUTHOR_ID, NOW).myStatus())
                .isEqualTo(MyStatus.AUTHOR);
        verify(postMembershipService, never()).membership(any(), any());
    }

    @Test
    @DisplayName("작성자와 비회원은 지원 기록을 찾지 않는다")
    void 작성자와_비회원은_지원을_찾지_않는다() {
        givenContestPost(5);
        givenViewedBefore(AUTHOR_ID);

        postDetailService.getPost(POST_ID, AUTHOR_ID, NOW);
        postDetailService.getPost(POST_ID, null, NOW);

        verify(applicationQueryService, never()).findMyApplication(any(), any());
    }

    private RecruitPost givenContestPost(int viewCount) {
        RecruitPost post =
                RecruitPost.withContest(
                        AUTHOR_ID,
                        3L,
                        "AI 팀원 모집",
                        "내용",
                        4,
                        NOW.toLocalDate(),
                        DEADLINE,
                        "https://example.com");
        ReflectionTestUtils.setField(post, "id", POST_ID);
        ReflectionTestUtils.setField(post, "viewCount", viewCount);
        given(recruitPostRepository.findById(POST_ID)).willReturn(Optional.of(post));
        given(contestLookupService.findSummary(3L))
                .willReturn(
                        Optional.of(
                                new ContestSummary(
                                        3L,
                                        "AI 챌린지",
                                        "IT/소프트웨어",
                                        DEADLINE,
                                        "https://img.example.com/a.png")));
        return post;
    }

    private BusinessException getPostFails(Long postId) {
        return assertThrows(
                BusinessException.class, () -> postDetailService.getPost(postId, null, NOW));
    }

    @Test
    @DisplayName("없는 글이면 404 POST_NOT_FOUND")
    void 없는_글이면_404() {
        given(recruitPostRepository.findById(99L)).willReturn(Optional.empty());

        assertThat(getPostFails(99L).getErrorCode()).isEqualTo(ErrorCode.POST_NOT_FOUND);
    }

    @Test
    @DisplayName("삭제된 글이면 404 POST_NOT_FOUND이고 조회수를 올리지 않는다")
    void 삭제된_글이면_404() {
        RecruitPost post =
                RecruitPost.withContest(
                        AUTHOR_ID, 3L, "삭제된 글", "내용", 4, NOW.toLocalDate(), DEADLINE, null);
        ReflectionTestUtils.setField(post, "deletedAt", NOW.minusDays(1));
        given(recruitPostRepository.findById(POST_ID)).willReturn(Optional.of(post));

        assertThat(getPostFails(POST_ID).getErrorCode()).isEqualTo(ErrorCode.POST_NOT_FOUND);
        verify(recruitPostRepository, never()).increaseViewCount(anyLong());
    }

    @Test
    @DisplayName("서비스 공모전 글은 공모전 썸네일을 대표 이미지로 쓰고 D-day를 계산한다")
    void 서비스_공모전_글_상세() {
        givenContestPost(5);

        PostDetailResponse response = postDetailService.getPost(POST_ID, null, NOW);

        assertThat(response.postId()).isEqualTo(POST_ID);
        assertThat(response.content()).isEqualTo("내용");
        assertThat(response.imageUrl()).isEqualTo("https://img.example.com/a.png");
        assertThat(response.contest().contestId()).isEqualTo(3L);
        assertThat(response.contest().isExternal()).isFalse();
        assertThat(response.contest().dDay()).isEqualTo(10);
        assertThat(response.contest().url()).isNull();
        assertThat(response.relatedUrl()).isEqualTo("https://example.com");
        assertThat(response.recruitEndDate()).isEqualTo(DEADLINE);
    }

    @Test
    @DisplayName("외부 공모전 글은 입력한 링크와 불러온 대표 이미지, 분야 이름을 보여 준다")
    void 외부_공모전_글_상세() {
        ExternalContest external =
                ExternalContest.of("외부 해커톤", 5L, DEADLINE, "https://hack.example.com");
        ReflectionTestUtils.setField(external, "imageUrl", "https://hack.example.com/og.png");
        RecruitPost post =
                RecruitPost.withExternalContest(
                        AUTHOR_ID, external, "해커톤", "내용", 3, NOW.toLocalDate(), DEADLINE, null);
        ReflectionTestUtils.setField(post, "id", POST_ID);
        given(recruitPostRepository.findById(POST_ID)).willReturn(Optional.of(post));
        given(contestLookupService.findCategoryNames(Set.of(5L))).willReturn(Map.of(5L, "기타"));

        PostDetailResponse response = postDetailService.getPost(POST_ID, null, NOW);

        assertThat(response.contest().isExternal()).isTrue();
        assertThat(response.contest().contestId()).isNull();
        assertThat(response.contest().categoryName()).isEqualTo("기타");
        assertThat(response.contest().url()).isEqualTo("https://hack.example.com");
        assertThat(response.imageUrl()).isEqualTo("https://hack.example.com/og.png");
    }

    @Test
    @DisplayName("외부 공모전 글에 올린 사진이 있으면 첫 장이 대표 이미지이고 사진 목록을 함께 준다 (PST-007 ⑤)")
    void 올린_사진이_og_image보다_먼저() {
        ExternalContest external =
                ExternalContest.of("외부 해커톤", 5L, DEADLINE, "https://hack.example.com");
        ReflectionTestUtils.setField(external, "imageUrl", "https://hack.example.com/og.png");
        RecruitPost post =
                RecruitPost.withExternalContest(
                        AUTHOR_ID, external, "해커톤", "내용", 3, NOW.toLocalDate(), DEADLINE, null);
        ReflectionTestUtils.setField(post, "id", POST_ID);
        given(recruitPostRepository.findById(POST_ID)).willReturn(Optional.of(post));
        given(contestLookupService.findCategoryNames(Set.of(5L))).willReturn(Map.of(5L, "기타"));
        List<PostImageResponse> images =
                List.of(
                        new PostImageResponse(11L, "/uploads/post/first.png"),
                        new PostImageResponse(12L, "/uploads/post/second.png"));
        given(postImageService.findImages(POST_ID)).willReturn(images);

        PostDetailResponse response = postDetailService.getPost(POST_ID, null, NOW);

        assertThat(response.imageUrl()).isEqualTo("/uploads/post/first.png");
        assertThat(response.images()).containsExactlyElementsOf(images);
    }

    @Test
    @DisplayName("서비스 공모전 글은 사진 목록이 비어 있고 사진을 찾지 않는다 (PST-007 ①)")
    void 서비스_공모전_글은_사진_목록이_비어_있다() {
        givenContestPost(5);

        PostDetailResponse response = postDetailService.getPost(POST_ID, null, NOW);

        assertThat(response.images()).isEmpty();
        verify(postImageService, never()).findImages(anyLong());
    }

    @Test
    @DisplayName("비회원이 열면 myStatus NONE이고 조회수를 올리지 않는다")
    void 비회원은_조회수를_올리지_않는다() {
        givenContestPost(5);

        PostDetailResponse response = postDetailService.getPost(POST_ID, null, NOW);

        assertThat(response.myStatus()).isEqualTo(MyStatus.NONE);
        assertThat(response.myApplicationId()).isNull();
        assertThat(response.viewCount()).isEqualTo(5);
        verify(recruitPostRepository, never()).touchStaleView(any(), any(), any(), any());
        verify(recruitPostRepository, never()).insertViewIfAbsent(any(), any(), any());
        verify(recruitPostRepository, never()).increaseViewCount(anyLong());
    }

    @Test
    @DisplayName("작성자가 열면 myStatus AUTHOR")
    void 작성자는_AUTHOR() {
        givenContestPost(5);
        given(recruitPostRepository.touchStaleView(POST_ID, AUTHOR_ID, NOW, NOW.minusHours(24)))
                .willReturn(0);
        given(recruitPostRepository.insertViewIfAbsent(POST_ID, AUTHOR_ID, NOW)).willReturn(0);

        assertThat(postDetailService.getPost(POST_ID, AUTHOR_ID, NOW).myStatus())
                .isEqualTo(MyStatus.AUTHOR);
    }

    @Test
    @DisplayName("회원이 처음 열면 기록을 넣고 조회수를 1 올린다")
    void 회원_첫_조회는_조회수가_오른다() {
        givenContestPost(5);
        given(recruitPostRepository.touchStaleView(POST_ID, VIEWER_ID, NOW, NOW.minusHours(24)))
                .willReturn(0);
        given(recruitPostRepository.insertViewIfAbsent(POST_ID, VIEWER_ID, NOW)).willReturn(1);

        PostDetailResponse response = postDetailService.getPost(POST_ID, VIEWER_ID, NOW);

        verify(recruitPostRepository).increaseViewCount(POST_ID);
        assertThat(response.viewCount()).isEqualTo(6);
        assertThat(response.myStatus()).isEqualTo(MyStatus.NONE);
    }

    @Test
    @DisplayName("같은 회원이 24시간 안에 다시 열면 조회수가 오르지 않는다")
    void 회원_24시간_안_재조회는_오르지_않는다() {
        givenContestPost(5);
        given(recruitPostRepository.touchStaleView(POST_ID, VIEWER_ID, NOW, NOW.minusHours(24)))
                .willReturn(0);
        given(recruitPostRepository.insertViewIfAbsent(POST_ID, VIEWER_ID, NOW)).willReturn(0);

        PostDetailResponse response = postDetailService.getPost(POST_ID, VIEWER_ID, NOW);

        verify(recruitPostRepository, never()).increaseViewCount(anyLong());
        assertThat(response.viewCount()).isEqualTo(5);
    }

    @Test
    @DisplayName("24시간이 지나 다시 열면 기록을 갱신하고 조회수를 1 올린다")
    void 회원_24시간_지난_재조회는_오른다() {
        givenContestPost(5);
        given(recruitPostRepository.touchStaleView(POST_ID, VIEWER_ID, NOW, NOW.minusHours(24)))
                .willReturn(1);

        PostDetailResponse response = postDetailService.getPost(POST_ID, VIEWER_ID, NOW);

        verify(recruitPostRepository).increaseViewCount(POST_ID);
        verify(recruitPostRepository, never()).insertViewIfAbsent(any(), any(), any());
        assertThat(response.viewCount()).isEqualTo(6);
    }
}
