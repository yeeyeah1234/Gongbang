package com.gongbang.invitation.repository;

import com.gongbang.invitation.domain.InvitationStatus;
import com.gongbang.invitation.domain.TeamInvitation;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TeamInvitationRepository extends JpaRepository<TeamInvitation, Long> {

    /** 초대 수락 시 잠금 순서(recruit_post → team_invitation)를 지키기 위해 엔티티를 1차 캐시에 올리지 않고 핵심 메타만 읽는다. */
    interface InvitationMeta {
        Long getPostId();

        Long getInviteeId();

        InvitationStatus getStatus();
    }

    @Query(
            "select i.postId as postId, i.inviteeId as inviteeId, i.status as status"
                    + " from TeamInvitation i where i.id = :id")
    Optional<InvitationMeta> findMetaById(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from TeamInvitation i where i.id = :id")
    Optional<TeamInvitation> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select i from TeamInvitation i"
                    + " where i.postId = :postId and i.inviteeId = :inviteeId")
    Optional<TeamInvitation> findByPostIdAndInviteeIdForUpdate(
            @Param("postId") Long postId, @Param("inviteeId") Long inviteeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from TeamInvitation i where i.postId = :postId and i.status = :status")
    List<TeamInvitation> findByPostIdAndStatusForUpdate(
            @Param("postId") Long postId, @Param("status") InvitationStatus status);

    /** MY-11: 이 회원이 해당 상태로 받은 초대의 모집글 ID. 탈퇴 때 모집글을 먼저 잠그려고 값으로만 읽는다. */
    @Query(
            "select i.postId from TeamInvitation i"
                    + " where i.inviteeId = :inviteeId and i.status = :status")
    List<Long> findPostIdsByInviteeIdAndStatus(
            @Param("inviteeId") Long inviteeId, @Param("status") InvitationStatus status);

    /** MY-11: 이 회원이 받은 해당 상태 초대를 모두 잠근다 (모집글 행을 잠근 뒤에 부른다). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select i from TeamInvitation i"
                    + " where i.inviteeId = :inviteeId and i.status = :status"
                    + " order by i.postId asc, i.id asc")
    List<TeamInvitation> findByInviteeIdAndStatusForUpdate(
            @Param("inviteeId") Long inviteeId, @Param("status") InvitationStatus status);

    List<TeamInvitation> findByIdIn(Collection<Long> ids);
}
