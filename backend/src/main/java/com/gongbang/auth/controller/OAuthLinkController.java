package com.gongbang.auth.controller;

import com.gongbang.auth.domain.LoginMember;
import com.gongbang.auth.oauth.OAuthLinkFlow;
import com.gongbang.global.common.ApiResponse;
import com.gongbang.member.service.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/me/social-connections")
public class OAuthLinkController {
    private final OAuthLinkFlow flow;
    private final MemberService members;

    @GetMapping
    public ApiResponse<?> list(@AuthenticationPrincipal LoginMember me) {
        var member = members.getActiveMember(me.getMemberId());
        return ApiResponse.success(
                Map.of(
                        "google",
                        member.getGoogleId() != null,
                        "kakao",
                        member.getKakaoId() != null));
    }

    @PostMapping("/{provider}/start")
    public ApiResponse<?> start(
            @AuthenticationPrincipal LoginMember me,
            @PathVariable String provider,
            HttpServletRequest request) {
        return ApiResponse.success(Map.of("url", flow.start(me.getMemberId(), provider, request)));
    }
}
