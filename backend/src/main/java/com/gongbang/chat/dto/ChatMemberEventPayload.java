package com.gongbang.chat.dto;

import com.gongbang.chat.domain.ChatMessageType;
import com.gongbang.chat.domain.ChatRoomType;
import java.time.LocalDateTime;

/** 전역 실시간 채팅 팝업 알림 및 목록 갱신 페이로드 (`WS /sub/members/{memberId}/events`, type: `CHAT_MESSAGE`). */
public record ChatMemberEventPayload(
        Long teamId,
        String teamName,
        Long roomId,
        ChatRoomType roomType,
        String roomName,
        Long messageId,
        ChatMessageType messageType,
        Long senderId,
        String senderNickname,
        String senderProfileImageUrl,
        String content,
        ChatRoomResponse.LastMessageInfo lastMessage,
        long unreadCount,
        LocalDateTime updatedAt) {}
