package com.gongbang.admin.controller;

import com.gongbang.admin.service.AdminRoleRevocationService;
import com.gongbang.auth.domain.LoginMember;
import com.gongbang.global.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/role-revocation-votes")
@RequiredArgsConstructor
public class AdminRoleRevocationController {
    private final AdminRoleRevocationService service;

    public record Vote(Boolean approve) {}

    public record Request(Long targetId, String reason) {}

    @PostMapping
    public ApiResponse<AdminRoleRevocationService.Item> request(
            @AuthenticationPrincipal LoginMember me, @RequestBody Request body) {
        return ApiResponse.success(
                service.request(me.getMemberId(), body.targetId(), body.reason()));
    }

    @GetMapping
    public ApiResponse<Page<AdminRoleRevocationService.Item>> list(
            @AuthenticationPrincipal LoginMember me, @RequestParam(defaultValue = "0") int page) {
        return ApiResponse.success(service.list(me.getMemberId(), page));
    }

    @PostMapping("/{id}/votes")
    public ApiResponse<AdminRoleRevocationService.Item> vote(
            @AuthenticationPrincipal LoginMember me,
            @PathVariable Long id,
            @RequestBody Vote body) {
        return ApiResponse.success(service.vote(me.getMemberId(), id, body.approve()));
    }

    @GetMapping("/{id}")
    public ApiResponse<AdminRoleRevocationService.Item> get(
            @AuthenticationPrincipal LoginMember me, @PathVariable Long id) {
        return ApiResponse.success(service.get(me.getMemberId(), id));
    }
}
