package com.gongbang.application.service;

import com.gongbang.application.domain.Application;
import com.gongbang.application.domain.ApplicationStatus;
import com.gongbang.application.dto.ApplicantListResponse;
import com.gongbang.application.dto.ApplicantListResponse.Counts;
import com.gongbang.application.dto.ApplicantListResponse.Item;
import com.gongbang.application.dto.ApplicantListResponse.MemberInfo;
import com.gongbang.application.repository.ApplicationRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.dto.ApplicantProfile;
import com.gongbang.member.service.MemberService;
import com.gongbang.post.domain.RecruitPost;
import com.gongbang.post.service.PostManagerService;
import com.gongbang.post.service.PostQueryService;
import com.gongbang.team.service.TeamService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** REC-003 지원자 관리 모달의 목록. 모집글 도메인을 부르므로 ApplicationQueryService(모집글 상세가 부름)와 나눠 순환을 막는다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ApplicantQueryService {

    // 지원자 관리 모달의 탭 (②). CLOSED는 삭제된 글의 지원이라 탭이 없다.
    static final Set<ApplicationStatus> TABS =
            Set.of(
                    ApplicationStatus.PENDING,
                    ApplicationStatus.ACCEPTED,
                    ApplicationStatus.REJECTED);

    private final ApplicationRepository applicationRepository;
    private final PostQueryService postQueryService;
    private final MemberService memberService;
    private final TeamService teamService;
    private final PostManagerService postManagerService;

    /**
     * REC-003 지원자 목록. 팀장(팀이 없으면 작성자)만 본다. 탭별 인원 수와 고른 탭의 지원자를 먼저 지원한 순으로 준다. 수락 탭과 그 인원 수에는 현재 팀원만
     * 넣는다.
     *
     * @param memberId 로그인 회원 ID (인증 모듈에서 받는다)
     * @param status PENDING / ACCEPTED / REJECTED. null이면 PENDING (처음엔 대기 탭)
     */
    public ApplicantListResponse getApplicants(Long memberId, Long postId, String status) {
        ApplicationStatus tab = parseTab(status);
        RecruitPost post = postQueryService.getActivePost(postId);
        postManagerService.requireManager(post, memberId);

        List<Application> accepted = acceptedTeamMembers(postId);
        List<Application> applications =
                tab == ApplicationStatus.ACCEPTED
                        ? accepted
                        : applicationRepository.findByPostIdAndStatusOrderByCreatedAtAscIdAsc(
                                postId, tab);
        Map<Long, ApplicantProfile> profiles =
                memberService.getApplicantProfiles(
                        applications.stream().map(Application::getApplicantId).distinct().toList());
        List<Item> items =
                applications.stream()
                        .map(
                                application ->
                                        Item.of(
                                                application,
                                                member(application.getApplicantId(), profiles)))
                        .toList();
        return new ApplicantListResponse(counts(postId, accepted.size()), items);
    }

    /**
     * 수락된 지원 중 지원자가 지금도 팀원인 것. 팀을 나갔거나 강제 퇴장·탈퇴한 회원은 지원 행이 「수락」으로 남아도 보여 주지 않고, 다시 합류하면 다시 보인다. 팀원
     * 여부의 기준은 team_member 하나다 (AGENTS.md 6). 팀이 없는 글은 수락한 사람이 없다.
     */
    private List<Application> acceptedTeamMembers(Long postId) {
        return teamService
                .findTeamIdByPostId(postId)
                .map(
                        teamId -> {
                            Set<Long> memberIds =
                                    Set.copyOf(teamService.findActiveMemberIds(teamId));
                            return applicationRepository
                                    .findByPostIdAndStatusOrderByCreatedAtAscIdAsc(
                                            postId, ApplicationStatus.ACCEPTED)
                                    .stream()
                                    .filter(a -> memberIds.contains(a.getApplicantId()))
                                    .toList();
                        })
                .orElseGet(List::of);
    }

    /** REC-003 ③: 일괄 조회 결과로 응답을 구성하고 탈퇴 회원의 ID·null 표시를 유지한다. */
    private MemberInfo member(Long memberId, Map<Long, ApplicantProfile> profiles) {
        ApplicantProfile profile = profiles.get(memberId);
        return profile == null
                ? new MemberInfo(memberId, null, null, null, null)
                : new MemberInfo(
                        memberId,
                        profile.nickname(),
                        profile.profileImageUrl(),
                        profile.major(),
                        profile.bio());
    }

    private Counts counts(Long postId, long accepted) {
        Map<ApplicationStatus, Long> byStatus = new EnumMap<>(ApplicationStatus.class);
        for (Object[] row : applicationRepository.countByStatus(postId)) {
            byStatus.put((ApplicationStatus) row[0], (Long) row[1]);
        }
        return new Counts(
                byStatus.getOrDefault(ApplicationStatus.PENDING, 0L),
                accepted,
                byStatus.getOrDefault(ApplicationStatus.REJECTED, 0L));
    }

    private static ApplicationStatus parseTab(String status) {
        if (status == null) {
            return ApplicationStatus.PENDING;
        }
        try {
            ApplicationStatus tab = ApplicationStatus.valueOf(status);
            if (TABS.contains(tab)) {
                return tab;
            }
        } catch (IllegalArgumentException ignored) {
            // 아래에서 400
        }
        throw new BusinessException(ErrorCode.INVALID_INPUT);
    }
}
