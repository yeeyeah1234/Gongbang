package com.gongbang.member.dto;

/** REC-003 내부 일괄 조회용. 비활성·없는 회원은 ID 외 필드를 null로 반환한다. */
public record ApplicantProfile(
        Long memberId, String nickname, String profileImageUrl, String major, String bio) {}
