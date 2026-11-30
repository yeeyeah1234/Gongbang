package com.gongbang.chat.dto;

import com.gongbang.chat.domain.ChatRoomType;

/** 전역 미니 메신저용 내 전체 채팅방 목록 응답 (`GET /api/chat-rooms`). */
public record MyChatRoomResponse(
        Long teamId,
        String teamName,
        boolean isTeamEnded,
        Long roomId,
        ChatRoomType type,
        String name,
        ChatRoomResponse.PartnerInfo partner,
        ChatRoomResponse.LastMessageInfo lastMessage,
        long unreadCount) {}
