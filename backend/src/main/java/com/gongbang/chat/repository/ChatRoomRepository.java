package com.gongbang.chat.repository;

import com.gongbang.chat.domain.ChatRoom;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 채팅방 JPA 레포지토리. */
public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    Optional<ChatRoom> findByRoomKey(String roomKey);

    /** 동시 1:1 채팅방 생성 경합 시 중복 키 예외(500) 대신 기존 방을 그대로 쓸 수 있도록 INSERT IGNORE를 수행한다. */
    @Modifying
    @Query(
            value =
                    "INSERT IGNORE INTO chat_room (team_id, type, room_key, created_at)"
                            + " VALUES (:teamId, :type, :roomKey, :createdAt)",
            nativeQuery = true)
    int insertIgnore(
            @Param("teamId") Long teamId,
            @Param("type") String type,
            @Param("roomKey") String roomKey,
            @Param("createdAt") LocalDateTime createdAt);

    List<ChatRoom> findAllByTeamId(Long teamId);

    /** 특정 팀에서 회원이 참여 중인 채팅방 목록을 최신 활동순(마지막 메시지 → 생성 시각)으로 조회한다. */
    @Query(
            "select r from ChatRoom r"
                    + " join ChatRoomMember crm on crm.id.chatRoomId = r.id"
                    + " where r.teamId = :teamId and crm.id.memberId = :memberId"
                    + " order by coalesce(r.lastMessageAt, r.createdAt) desc, r.id desc")
    List<ChatRoom> findJoinedRoomsOrderByRecent(
            @Param("teamId") Long teamId, @Param("memberId") Long memberId);

    /** 여러 팀에 걸쳐 회원이 참여 중인 채팅방 목록을 최신 활동순으로 조회한다. */
    @Query(
            "select r from ChatRoom r"
                    + " join ChatRoomMember crm on crm.id.chatRoomId = r.id"
                    + " where r.teamId in :teamIds and crm.id.memberId = :memberId"
                    + " order by coalesce(r.lastMessageAt, r.createdAt) desc, r.id desc")
    List<ChatRoom> findJoinedRoomsByTeamIdsOrderByRecent(
            @Param("teamIds") Collection<Long> teamIds, @Param("memberId") Long memberId);
}
