package com.gongbang.post.service;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.post.domain.RecruitPost;
import com.gongbang.team.service.TeamMemberService;
import com.gongbang.team.service.TeamService;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 지원자 관리(REC-003~005), 수동 모집 완료(REC-006 ②), 팀 초대(NET-02)를 맡는 회원. 팀이 있으면 현재 팀장이고, 팀이 없으면(첫 수락 전)
 * 작성자다 (#255 B안).
 */
@Service
@RequiredArgsConstructor
@Transactional
public class PostManagerService {

    private final TeamService teamService;
    private final TeamMemberService teamMemberService;

    public Long managerId(RecruitPost post) {
        return teamService
                .findTeamIdByPostId(post.getId())
                .flatMap(teamMemberService::findLeaderId)
                .orElse(post.getAuthorId());
    }

    /** 맡은 회원이 아니면 403: 팀이 있으면 NOT_TEAM_LEADER, 없으면 NOT_POST_AUTHOR. */
    public void requireManager(RecruitPost post, Long memberId) {
        require(
                post,
                memberId,
                teamService
                        .findTeamIdByPostId(post.getId())
                        .flatMap(teamMemberService::findLeaderId));
    }

    /** 수락·모집 완료처럼 바꾸는 요청용. 모집글 행을 잠근 뒤에 부른다 (잠금 순서 recruit_post → team → team_member). */
    public void requireManagerForUpdate(RecruitPost post, Long memberId) {
        require(
                post,
                memberId,
                teamService.findTeamIdByPostId(post.getId()).flatMap(teamService::lockLeaderId));
    }

    private void require(RecruitPost post, Long memberId, Optional<Long> leaderId) {
        if (!leaderId.orElse(post.getAuthorId()).equals(memberId)) {
            throw new BusinessException(
                    leaderId.isPresent() ? ErrorCode.NOT_TEAM_LEADER : ErrorCode.NOT_POST_AUTHOR);
        }
    }
}
