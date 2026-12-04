package com.gongbang.chat.service;

import com.gongbang.chat.domain.ChatMessage;
import com.gongbang.chat.domain.ChatMessageType;
import com.gongbang.chat.domain.ChatRoom;
import com.gongbang.chat.domain.ChatRoomMember;
import com.gongbang.chat.domain.ChatRoomType;
import com.gongbang.chat.dto.ChatMemberEventPayload;
import com.gongbang.chat.dto.ChatMessageResponse;
import com.gongbang.chat.dto.ChatRoomListUpdateEvent;
import com.gongbang.chat.dto.ChatRoomResponse;
import com.gongbang.chat.repository.ChatMessageRepository;
import com.gongbang.chat.repository.ChatRoomMemberRepository;
import com.gongbang.chat.repository.ChatRoomRepository;
import com.gongbang.global.websocket.UserEventMessage;
import com.gongbang.member.dto.MemberProfileSummary;
import com.gongbang.member.service.MemberService;
import com.gongbang.team.service.TeamService;
import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** 채팅 저장·읽음 트랜잭션 커밋 후(`AFTER_COMMIT`) STOMP 메시지를 브로커로 전송한다. */
@Component
@RequiredArgsConstructor
public class ChatMessageAfterCommitListener {

    private final SimpMessagingTemplate messagingTemplate;
    private final ChatRoomRepository chatRoomRepository;
    private final ChatRoomMemberRepository chatRoomMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final MemberService memberService;
    private final TeamService teamService;
    private final ChatMessageMapper chatMessageMapper;

    /** 새 메시지 저장이 커밋되면 채팅방 구독자, 팀별 목록, 개인 전역 이벤트 채널(`/sub/members/{id}/events`)로 알린다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onMessageSent(ChatMessageSentEvent event) {
        ChatMessage message = event.message();
        ChatRoom room = chatRoomRepository.findById(event.roomId()).orElse(null);
        ChatRoomType roomType = room != null ? room.getType() : ChatRoomType.TEAM;
        List<ChatRoomMember> participants =
                chatRoomMemberRepository.findAllByIdChatRoomId(event.roomId());

        Set<Long> profileIds = new LinkedHashSet<>();
        if (message.getSenderId() != null) {
            profileIds.add(message.getSenderId());
        }
        if (roomType == ChatRoomType.DIRECT) {
            for (ChatRoomMember crm : participants) {
                if (crm.getId().getMemberId() != null) {
                    profileIds.add(crm.getId().getMemberId());
                    if (room != null) {
                        room.extractDirectPartnerId(crm.getId().getMemberId())
                                .ifPresent(profileIds::add);
                    }
                }
            }
        }
        Map<Long, MemberProfileSummary> profiles =
                profileIds.isEmpty()
                        ? Map.of()
                        : memberService.getProfileSummaries(List.copyOf(profileIds));
        Map<Long, String> fileUrls =
                message.getFileId() != null
                        ? chatMessageMapper.resolveFileUrls(List.of(message.getFileId()))
                        : Map.of();

        ChatMessageResponse response =
                chatMessageMapper.toMessageResponse(message, profiles, fileUrls);
        messagingTemplate.convertAndSend(roomDestination(event.roomId()), response);

        ChatRoomResponse.LastMessageInfo lastMessageInfo =
                chatMessageMapper.toLastMessageInfo(message, profiles);
        LocalDateTime updatedAt =
                message.getCreatedAt() != null ? message.getCreatedAt() : LocalDateTime.now();

        String teamName = resolveTeamName(event.teamId());
        Set<Long> activeTeamMembers =
                roomType == ChatRoomType.DIRECT
                        ? resolveActiveTeamMembers(event.teamId())
                        : Set.of();
        MemberProfileSummary senderProfile =
                message.getSenderId() != null ? profiles.get(message.getSenderId()) : null;
        String senderNickname =
                senderProfile != null
                        ? senderProfile.nickname()
                        : (message.getType() == ChatMessageType.SYSTEM ? "시스템" : "탈퇴한 사용자");
        String senderProfileImageUrl =
                senderProfile != null ? senderProfile.profileImageUrl() : null;
        String previewContent =
                message.getType() == ChatMessageType.IMAGE
                                && (message.getContent() == null || message.getContent().isBlank())
                        ? "사진을 보냈습니다."
                        : message.getContent();

        for (ChatRoomMember crm : participants) {
            Long participantId = crm.getId().getMemberId();
            long unreadCount = calculateUnreadCount(event.roomId(), message.getId(), crm);
            messagingTemplate.convertAndSend(
                    roomListDestination(event.teamId(), participantId),
                    new ChatRoomListUpdateEvent(
                            event.teamId(),
                            event.roomId(),
                            lastMessageInfo,
                            unreadCount,
                            updatedAt));

            String roomName =
                    resolveRoomNameForParticipant(
                            roomType,
                            room,
                            teamName,
                            participants,
                            participantId,
                            profiles,
                            activeTeamMembers);
            ChatMemberEventPayload memberPayload =
                    new ChatMemberEventPayload(
                            event.teamId(),
                            teamName,
                            event.roomId(),
                            roomType,
                            roomName,
                            message.getId(),
                            message.getType(),
                            message.getSenderId(),
                            senderNickname,
                            senderProfileImageUrl,
                            previewContent,
                            lastMessageInfo,
                            unreadCount,
                            updatedAt);
            messagingTemplate.convertAndSend(
                    memberEventsDestination(participantId),
                    new UserEventMessage("CHAT_MESSAGE", memberPayload, updatedAt));
        }
    }

    /** 읽음 처리가 커밋되면 본인 채팅방 목록 및 개인 전역 이벤트 채널의 안읽음 수를 0으로 갱신한다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRoomRead(ChatRoomReadEvent event) {
        ChatRoomListUpdateEvent listEvent =
                new ChatRoomListUpdateEvent(
                        event.teamId(), event.roomId(), event.lastMessage(), 0L, event.updatedAt());
        messagingTemplate.convertAndSend(
                roomListDestination(event.teamId(), event.memberId()), listEvent);
        messagingTemplate.convertAndSend(
                memberEventsDestination(event.memberId()),
                new UserEventMessage("CHAT_ROOM_READ", listEvent, event.updatedAt()));
    }

    static String roomDestination(Long roomId) {
        return "/sub/chat-rooms/" + roomId;
    }

    static String roomListDestination(Long teamId, Long memberId) {
        return "/sub/teams/" + teamId + "/members/" + memberId + "/chat-rooms";
    }

    static String memberEventsDestination(Long memberId) {
        return "/sub/members/" + memberId + "/events";
    }

    private String resolveTeamName(Long teamId) {
        try {
            String name = teamService.getTeamName(teamId);
            return name != null && !name.isBlank() ? name : "팀 채팅";
        } catch (RuntimeException ignored) {
            return "팀 채팅";
        }
    }

    private Set<Long> resolveActiveTeamMembers(Long teamId) {
        try {
            List<Long> ids = teamService.findActiveMemberIds(teamId);
            return ids != null ? Set.copyOf(ids) : Set.of();
        } catch (RuntimeException ignored) {
            return Set.of();
        }
    }

    private static String resolveRoomNameForParticipant(
            ChatRoomType roomType,
            ChatRoom room,
            String teamName,
            List<ChatRoomMember> participants,
            Long participantId,
            Map<Long, MemberProfileSummary> profiles,
            Set<Long> activeTeamMembers) {
        if (roomType == ChatRoomType.TEAM) {
            return teamName;
        }
        Long partnerId =
                participants.stream()
                        .map(crm -> crm.getId().getMemberId())
                        .filter(id -> id != null && !Objects.equals(id, participantId))
                        .findFirst()
                        .or(
                                () ->
                                        room != null
                                                ? room.extractDirectPartnerId(participantId)
                                                : java.util.Optional.empty())
                        .orElse(null);
        if (partnerId == null) {
            return "1:1 채팅";
        }
        MemberProfileSummary profile = profiles.get(partnerId);
        if (profile == null) {
            return activeTeamMembers.contains(partnerId) ? "1:1 채팅" : "탈퇴한 사용자";
        }
        String nickname = profile.nickname();
        return (!activeTeamMembers.contains(partnerId) && !"탈퇴한 사용자".equals(nickname))
                ? nickname + " (나간 팀원)"
                : nickname;
    }

    private long calculateUnreadCount(Long roomId, Long latestMessageId, ChatRoomMember crm) {
        Long lastReadId = crm.getLastReadMessageId();
        if (lastReadId != null && lastReadId >= latestMessageId) {
            return 0L;
        }
        return lastReadId == null
                ? chatMessageRepository.countByChatRoomId(roomId)
                : chatMessageRepository.countByChatRoomIdAndIdGreaterThan(roomId, lastReadId);
    }
}
