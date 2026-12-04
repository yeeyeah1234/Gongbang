package com.gongbang.chat.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ChatMessageAfterCommitListenerTest {

    @Mock private SimpMessagingTemplate messagingTemplate;
    @Mock private ChatRoomRepository chatRoomRepository;
    @Mock private ChatRoomMemberRepository chatRoomMemberRepository;
    @Mock private ChatMessageRepository chatMessageRepository;
    @Mock private MemberService memberService;
    @Mock private TeamService teamService;
    @Mock private ObjectProvider<ChatFileUrlProvider> fileUrlProvider;

    private ChatMessageAfterCommitListener listener;

    @BeforeEach
    void setUp() {
        listener =
                new ChatMessageAfterCommitListener(
                        messagingTemplate,
                        chatRoomRepository,
                        chatRoomMemberRepository,
                        chatMessageRepository,
                        memberService,
                        teamService,
                        new ChatMessageMapper(fileUrlProvider));
    }

    @Test
    @DisplayName("메시지 커밋 후 방 구독자, 팀별 목록, 개인 전역 이벤트 채널(`/sub/members/{id}/events`)로 알린다")
    void 메시지_커밋_후_브로드캐스트() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 20, 14, 0);
        ChatRoom room = ChatRoom.create(10L, ChatRoomType.TEAM, "T:10");
        ReflectionTestUtils.setField(room, "id", 100L);
        ChatMessage message = ChatMessage.create(100L, 1L, ChatMessageType.TEXT, "안녕", null);
        ReflectionTestUtils.setField(message, "id", 50L);
        ReflectionTestUtils.setField(message, "createdAt", now);

        ChatRoomMember sender = ChatRoomMember.create(100L, 1L);
        sender.updateLastReadMessageId(50L);
        ChatRoomMember receiver = ChatRoomMember.create(100L, 2L);
        receiver.updateLastReadMessageId(47L);

        given(chatRoomRepository.findById(100L)).willReturn(Optional.of(room));
        given(teamService.getTeamName(10L)).willReturn("공방팀");
        given(memberService.getProfileSummaries(List.of(1L)))
                .willReturn(
                        Map.of(1L, new MemberProfileSummary(1L, "건우", "/img/1.png", List.of())));
        given(chatRoomMemberRepository.findAllByIdChatRoomId(100L))
                .willReturn(List.of(sender, receiver));
        given(chatMessageRepository.countByChatRoomIdAndIdGreaterThan(100L, 47L)).willReturn(3L);

        listener.onMessageSent(new ChatMessageSentEvent(10L, 100L, message));

        ArgumentCaptor<ChatMessageResponse> msgCaptor =
                ArgumentCaptor.forClass(ChatMessageResponse.class);
        verify(messagingTemplate).convertAndSend(eq("/sub/chat-rooms/100"), msgCaptor.capture());
        assertThat(msgCaptor.getValue().messageId()).isEqualTo(50L);
        assertThat(msgCaptor.getValue().sender().nickname()).isEqualTo("건우");

        ArgumentCaptor<ChatRoomListUpdateEvent> senderListCaptor =
                ArgumentCaptor.forClass(ChatRoomListUpdateEvent.class);
        verify(messagingTemplate)
                .convertAndSend(
                        eq("/sub/teams/10/members/1/chat-rooms"), senderListCaptor.capture());
        assertThat(senderListCaptor.getValue().unreadCount()).isZero();

        ArgumentCaptor<ChatRoomListUpdateEvent> receiverListCaptor =
                ArgumentCaptor.forClass(ChatRoomListUpdateEvent.class);
        verify(messagingTemplate)
                .convertAndSend(
                        eq("/sub/teams/10/members/2/chat-rooms"), receiverListCaptor.capture());
        assertThat(receiverListCaptor.getValue().unreadCount()).isEqualTo(3L);

        ArgumentCaptor<UserEventMessage> receiverGlobalCaptor =
                ArgumentCaptor.forClass(UserEventMessage.class);
        verify(messagingTemplate)
                .convertAndSend(eq("/sub/members/2/events"), receiverGlobalCaptor.capture());
        assertThat(receiverGlobalCaptor.getValue().type()).isEqualTo("CHAT_MESSAGE");
        ChatMemberEventPayload payload =
                (ChatMemberEventPayload) receiverGlobalCaptor.getValue().payload();
        assertThat(payload.teamName()).isEqualTo("공방팀");
        assertThat(payload.roomName()).isEqualTo("공방팀");
        assertThat(payload.senderNickname()).isEqualTo("건우");
        assertThat(payload.content()).isEqualTo("안녕");
        assertThat(payload.unreadCount()).isEqualTo(3L);
    }

    @Test
    @DisplayName("읽음 처리 커밋 후 개인 전역 이벤트 채널에도 CHAT_ROOM_READ를 발행한다")
    void 읽음_처리_후_전역_이벤트() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 20, 14, 5);
        ChatRoomResponse.LastMessageInfo lastMsg =
                new ChatRoomResponse.LastMessageInfo("안녕", "건우", now);

        listener.onRoomRead(new ChatRoomReadEvent(10L, 100L, 2L, lastMsg, now));

        ArgumentCaptor<UserEventMessage> eventCaptor =
                ArgumentCaptor.forClass(UserEventMessage.class);
        verify(messagingTemplate)
                .convertAndSend(eq("/sub/members/2/events"), eventCaptor.capture());
        assertThat(eventCaptor.getValue().type()).isEqualTo("CHAT_ROOM_READ");
        ChatRoomListUpdateEvent body = (ChatRoomListUpdateEvent) eventCaptor.getValue().payload();
        assertThat(body.roomId()).isEqualTo(100L);
        assertThat(body.unreadCount()).isZero();
    }

    @Test
    @DisplayName("1:1 채팅에서 상대가 팀에 재합류하면 채팅방 재참여 전이라도 브로드캐스트 방 이름에 나간 팀원이 붙지 않는다")
    void 일대일방_상대_재합류후_브로드캐스트_방이름() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 4, 18, 0);
        ChatRoom room = ChatRoom.create(10L, ChatRoomType.DIRECT, "D:10:1:2");
        ReflectionTestUtils.setField(room, "id", 101L);
        ChatMessage message = ChatMessage.create(101L, 1L, ChatMessageType.TEXT, "다시 왔나요", null);
        ReflectionTestUtils.setField(message, "id", 60L);
        ReflectionTestUtils.setField(message, "createdAt", now);

        ChatRoomMember onlyMe = ChatRoomMember.create(101L, 1L);

        given(chatRoomRepository.findById(101L)).willReturn(Optional.of(room));
        given(teamService.getTeamName(10L)).willReturn("공방팀");
        given(teamService.findActiveMemberIds(10L)).willReturn(List.of(1L, 2L));
        given(chatRoomMemberRepository.findAllByIdChatRoomId(101L)).willReturn(List.of(onlyMe));
        given(memberService.getProfileSummaries(List.of(1L, 2L)))
                .willReturn(
                        Map.of(
                                1L, new MemberProfileSummary(1L, "건우", "/img/1.png", List.of()),
                                2L, new MemberProfileSummary(2L, "상현", "/img/2.png", List.of())));

        listener.onMessageSent(new ChatMessageSentEvent(10L, 101L, message));

        ArgumentCaptor<UserEventMessage> captor = ArgumentCaptor.forClass(UserEventMessage.class);
        verify(messagingTemplate).convertAndSend(eq("/sub/members/1/events"), captor.capture());
        ChatMemberEventPayload payload = (ChatMemberEventPayload) captor.getValue().payload();
        assertThat(payload.roomName()).isEqualTo("상현");
    }
}
