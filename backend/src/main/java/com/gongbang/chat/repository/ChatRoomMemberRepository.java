package com.gongbang.chat.repository;

import com.gongbang.chat.domain.ChatRoomMember;
import com.gongbang.chat.domain.ChatRoomMemberId;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 채팅방 참여자 JPA 레포지토리. */
public interface ChatRoomMemberRepository extends JpaRepository<ChatRoomMember, ChatRoomMemberId> {

    /** 동시 채팅방 참여자 등록 경합 시 PK 중복 예외(500) 없이 멱등하게 등록한다. */
    @Modifying
    @Query(
            value =
                    "INSERT IGNORE INTO chat_room_member (chat_room_id, member_id, joined_at)"
                            + " VALUES (:chatRoomId, :memberId, :joinedAt)",
            nativeQuery = true)
    int insertIgnore(
            @Param("chatRoomId") Long chatRoomId,
            @Param("memberId") Long memberId,
            @Param("joinedAt") LocalDateTime joinedAt);

    void deleteByIdMemberId(Long memberId);

    boolean existsByIdChatRoomIdAndIdMemberId(Long chatRoomId, Long memberId);

    List<ChatRoomMember> findAllByIdChatRoomId(Long chatRoomId);

    List<ChatRoomMember> findAllByIdChatRoomIdIn(Collection<Long> chatRoomIds);

    List<ChatRoomMember> findAllByIdChatRoomIdInAndIdMemberId(
            Collection<Long> chatRoomIds, Long memberId);

    void deleteByIdChatRoomIdInAndIdMemberId(Collection<Long> chatRoomIds, Long memberId);
}
