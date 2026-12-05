package com.gongbang.chat.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 채팅방 엔티티 (`chat_room`). */
@Entity
@Table(name = "chat_room")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ChatRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "team_id", nullable = false)
    private Long teamId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 10)
    private ChatRoomType type;

    @Column(name = "room_key", nullable = false, unique = true, length = 60)
    private String roomKey;

    @Column(name = "last_message_at")
    private LocalDateTime lastMessageAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private ChatRoom(Long teamId, ChatRoomType type, String roomKey) {
        this.teamId = teamId;
        this.type = type;
        this.roomKey = roomKey;
    }

    /** 팀 전체 채팅방 키(`T:{teamId}`)를 생성한다. */
    public static String teamRoomKey(Long teamId) {
        return "T:" + teamId;
    }

    /** 1:1 채팅방 키(`D:{teamId}:{작은ID}:{큰ID}`)를 생성한다. */
    public static String directRoomKey(Long teamId, Long memberA, Long memberB) {
        long min = Math.min(memberA, memberB);
        long max = Math.max(memberA, memberB);
        return "D:" + teamId + ":" + min + ":" + max;
    }

    /** 새 채팅방을 생성한다. */
    public static ChatRoom create(Long teamId, ChatRoomType type, String roomKey) {
        return new ChatRoom(teamId, type, roomKey);
    }

    /** 1:1 채팅방 키(`D:{teamId}:{작은ID}:{큰ID}`)에서 내 회원 ID가 아닌 상대방 회원 ID를 추출한다. */
    public Optional<Long> extractDirectPartnerId(Long myMemberId) {
        if (type != ChatRoomType.DIRECT || myMemberId == null || roomKey == null) {
            return Optional.empty();
        }
        String[] parts = roomKey.split(":");
        if (parts.length != 4 || !"D".equals(parts[0])) {
            return Optional.empty();
        }
        try {
            long firstId = Long.parseLong(parts[2]);
            long secondId = Long.parseLong(parts[3]);
            if (firstId == myMemberId) {
                return Optional.of(secondId);
            }
            if (secondId == myMemberId) {
                return Optional.of(firstId);
            }
            return Optional.empty();
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    /** 마지막 메시지 전송 시각을 갱신한다. */
    public void touchLastMessage(LocalDateTime sentAt) {
        this.lastMessageAt = sentAt != null ? sentAt : LocalDateTime.now();
    }

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
