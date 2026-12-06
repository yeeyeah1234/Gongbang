package com.gongbang.admin.controller;

import com.gongbang.admin.service.AdminLoginUnlockService;
import com.gongbang.auth.domain.LoginMember;
import com.gongbang.global.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/login-unlock-votes")
@RequiredArgsConstructor
public class AdminLoginUnlockController {
    private final AdminLoginUnlockService service;

    public record Vote(Boolean approve) {}

    @GetMapping
    public ApiResponse<Page<AdminLoginUnlockService.Item>> list(
            @AuthenticationPrincipal LoginMember me, @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.success(service.list(me.getMemberId(), page));
    }

    @PostMapping("/{id}/votes")
    public ApiResponse<AdminLoginUnlockService.Item> vote(
            @AuthenticationPrincipal LoginMember me,
            @PathVariable Long id,
            @RequestBody Vote body) {
        return ApiResponse.success(service.vote(me.getMemberId(), id, body.approve()));
    }

    @GetMapping("/{id}")
    public ApiResponse<AdminLoginUnlockService.Item> get(
            @AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return ApiResponse.success(service.get(me.getMemberId(), id));
    }
}
