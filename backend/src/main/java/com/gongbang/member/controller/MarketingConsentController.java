package com.gongbang.member.controller;

import com.gongbang.auth.domain.LoginMember;
import com.gongbang.global.common.ApiResponse;
import com.gongbang.member.service.MarketingConsentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/members/me/marketing-consent")
public class MarketingConsentController {
    private final MarketingConsentService service;

    public record Consent(@NotNull Boolean agreed) {}

    @GetMapping
    public ApiResponse<Consent> get(@AuthenticationPrincipal LoginMember me) {
        return ApiResponse.success(new Consent(service.recipient(me.getMemberId()) != null));
    }

    @PutMapping
    public ApiResponse<Consent> update(
            @AuthenticationPrincipal LoginMember me, @Valid @RequestBody Consent request) {
        return ApiResponse.success(new Consent(service.update(me.getMemberId(), request.agreed())));
    }
}
