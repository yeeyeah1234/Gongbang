package com.gongbang.admin.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.admin.repository.*;
import com.gongbang.auth.domain.LoginMember;
import com.gongbang.auth.repository.RefreshTokenRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.*;
import com.gongbang.member.repository.MemberRepository;
import com.gongbang.member.service.*;
import com.gongbang.notification.repository.ServiceNoticeRepository;
import com.gongbang.notification.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class AdminListPageBoundsTest {
    @Mock AdminActivityRepository activities;
    @Mock AdminLoginUnlockRepository unlocks;
    @Mock AdminRoleRevocationRepository revocations;
    @Mock ServiceNoticeRepository notices;
    @Mock AdminMemberService admins;
    @Mock MemberService members;
    @Mock MemberRepository memberRepository;
    @Mock SeniorAdminAccessService access;
    @Mock AdminActivityTargetService targets;
    @Mock AdminActivityWriter audit;
    @Mock RefreshTokenRepository tokens;
    @Mock NotificationService notifications;
    @Mock EmailOutboxService emails;
    @InjectMocks AdminActivityQueryService activityService;
    @InjectMocks AdminLoginUnlockService unlockService;
    @InjectMocks AdminRoleRevocationService revocationService;
    @InjectMocks ServiceNoticeService noticeService;

    final LoginMember admin = new LoginMember(1L, MemberRole.ADMIN);

    @BeforeEach
    void allowAdmin() {
        var member = Member.createEmailMember("admin@test.local", "hash", "admin");
        member.grantAdmin();
        when(members.getActiveMember(1L)).thenReturn(member);
        when(access.isSeniorAdmin(1L)).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 107374183, 200000000, Integer.MAX_VALUE})
    void rejectsInvalidOffsetsBeforeDatabaseAccess(int page) {
        assertInvalid(() -> activityService.list(1L, "", page));
        assertInvalid(() -> unlockService.list(1L, page));
        assertInvalid(() -> revocationService.list(1L, page));
        assertInvalid(() -> noticeService.list(admin, page));
        verifyNoInteractions(activities, unlocks, revocations, notices);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 107374182})
    void acceptsNormalPagesAndLargestSupportedOffset(int page) {
        when(activities.findVisible(eq(true), eq(""), any())).thenReturn(Page.empty());
        when(unlocks.findAll(any(Pageable.class))).thenReturn(Page.empty());
        when(revocations.findAll(any(Pageable.class))).thenReturn(Page.empty());
        when(notices.findAll(any(Pageable.class))).thenReturn(Page.empty());
        assertThat(activityService.list(1L, "", page)).isEmpty();
        assertThat(unlockService.list(1L, page)).isEmpty();
        assertThat(revocationService.list(1L, page)).isEmpty();
        assertThat(noticeService.list(admin, page)).isEmpty();
        verify(unlocks).findAll(argThat((Pageable p) -> p.getOffset() == (long) page * 20));
    }

    private void assertInvalid(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
    }
}
