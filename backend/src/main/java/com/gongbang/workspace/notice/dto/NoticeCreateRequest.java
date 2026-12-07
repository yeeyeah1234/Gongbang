package com.gongbang.workspace.notice.dto;

/**
 * NTC-01 작성. 제목 1~50자, 내용 1~2000자 (앞뒤 공백을 뺀 뒤 센다). 값 검사는 service가 한다. pinned가 없으면(null) 고정하지 않는다.
 */
public record NoticeCreateRequest(String title, String content, Boolean pinned, Boolean required) {

    public NoticeCreateRequest(String title, String content, Boolean pinned) {
        this(title, content, pinned, false);
    }

    public boolean requiredOrFalse() {
        return Boolean.TRUE.equals(required);
    }

    public boolean pinnedOrFalse() {
        return Boolean.TRUE.equals(pinned);
    }
}
