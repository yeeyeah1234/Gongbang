package com.gongbang.workspace.notice.dto;

import java.time.LocalDateTime;
import java.util.List;

/**
 * NTC-07 공지 읽음 확인. 팀원 모두에게 읽음/전체 수를 내려주고, 팀장에게만 읽은·안 읽은 팀원 목록을 내려준다 (팀원이면 readers·unreaders는 null).
 */
public record NoticeReadStatusResponse(
        int readCount, int totalCount, List<Reader> readers, List<Unreader> unreaders) {

    public record Reader(Long memberId, String nickname, LocalDateTime readAt) {}

    public record Unreader(Long memberId, String nickname) {}
}
