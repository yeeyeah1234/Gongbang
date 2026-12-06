package com.gongbang.auth.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.auth.domain.VerificationPurpose;
import com.gongbang.auth.dto.LoginRequest;
import com.gongbang.auth.jwt.JwtProvider;
import com.gongbang.auth.repository.RefreshTokenRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.Member;
import com.gongbang.member.service.MemberService;
import com.gongbang.notification.service.EmailOutboxService;
import com.gongbang.notification.service.NotificationService;
import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class LoginExtraVerificationTest {
    MemberService members = mock(MemberService.class);
    EmailVerificationService verification = mock(EmailVerificationService.class);
    PasswordEncoder passwords = mock(PasswordEncoder.class);
    EmailOutboxService outbox = mock(EmailOutboxService.class);
    AuthService service =
            new AuthService(
                    members,
                    verification,
                    mock(RefreshTokenRepository.class),
                    mock(JwtProvider.class),
                    passwords,
                    mock(RateLimiter.class),
                    outbox,
                    mock(NotificationService.class),
                    mock(com.gongbang.admin.service.AdminLoginUnlockService.class));

    Member failed(int count) {
        var member = Member.createEmailMember("member@test.local", "hash", "회원");
        for (int i = 0; i < count; i++) member.increaseLoginFail(LocalDateTime.now());
        when(members.findByEmailForUpdate(member.getEmail())).thenReturn(Optional.of(member));
        return member;
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {5, 10})
    void 비밀번호재설정은추가인증과잠금을초기화한다(int failCount) {
        var member = failed(failCount);
        when(verification.requireVerifiedEmail(
                        "reset", VerificationPurpose.RESET, member.getEmail()))
                .thenReturn(member.getEmail());
        when(passwords.encode("newPassword1!")).thenReturn("new-hash");
        service.resetPassword(member.getEmail(), "reset", "newPassword1!");
        assertThat(member.getPasswordHash()).isEqualTo("new-hash");
        assertThat(member.getLoginFailCount()).isZero();
        assertThat(member.needsExtraVerification()).isFalse();
        assertThat(member.isLocked(LocalDateTime.now())).isFalse();
    }

    void expectError(String token, ErrorCode code) {
        assertThatThrownBy(
                        () ->
                                service.login(
                                        new LoginRequest(
                                                "member@test.local", "password", false, token),
                                        "127.0.0.1"))
                .isInstanceOfSatisfying(
                        BusinessException.class, e -> assertThat(e.getErrorCode()).isEqualTo(code));
    }

    @Test
    void 다섯번째실패는서버추가인증상태로전환하되응답은동일하다() {
        var member = failed(4);
        expectError(null, ErrorCode.LOGIN_FAILED);
        assertThat(member.needsExtraVerification()).isTrue();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" "})
    void 새로연로그인에서도추가인증제한은유지하되실패응답은동일하다(String token) {
        var member = failed(5);
        expectError(token, ErrorCode.LOGIN_FAILED);
        assertThat(member.getLoginFailCount()).isEqualTo(5);
        verifyNoInteractions(verification);
        verify(passwords).matches("password", "hash");
    }

    @Test
    void 만료된인증으로는추가인증을통과할수없다() {
        var member = failed(5);
        when(verification.requireVerifiedEmail(
                        "expired", VerificationPurpose.LOGIN, member.getEmail()))
                .thenThrow(new BusinessException(ErrorCode.TOKEN_EXPIRED));
        expectError("expired", ErrorCode.TOKEN_EXPIRED);
        assertThat(member.needsExtraVerification()).isTrue();
        verifyNoInteractions(passwords);
    }

    @Test
    void 재인증후에도비밀번호검사를한다() {
        var member = failed(5);
        when(verification.requireVerifiedEmail(
                        "renewed", VerificationPurpose.LOGIN, member.getEmail()))
                .thenReturn(member.getEmail());
        expectError("renewed", ErrorCode.LOGIN_FAILED);
        verify(passwords).matches("password", "hash");
        assertThat(member.needsExtraVerification()).isFalse();
    }

    @Test
    void fifthFailureQueuesAlertOnlyOnceToStoredMember() {
        var member = failed(4);
        expectError(null, ErrorCode.LOGIN_FAILED);
        expectError(null, ErrorCode.LOGIN_FAILED);
        verify(outbox, times(1)).enqueueLoginVerificationRequired(member);
        verifyNoMoreInteractions(outbox);
    }

    @Test
    void correctPasswordStillRequiresEmailAfterFiveFailures() {
        failed(5);
        when(passwords.matches("password", "hash")).thenReturn(true);
        expectError(null, ErrorCode.EXTRA_VERIFICATION_REQUIRED);
    }

    @Test
    void unknownEmailRunsPasswordHashCheckAndReturnsSameError() {
        when(passwords.encode(anyString())).thenReturn("dummy-hash");
        service.initializeDummyPassword();
        expectError(null, ErrorCode.LOGIN_FAILED);
        verify(passwords).matches("password", "dummy-hash");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, 4, 5, 9, 10})
    void passwordFailureDoesNotDiscloseCountOrLockState(int count) {
        failed(count);
        assertThatThrownBy(
                        () ->
                                service.login(
                                        new LoginRequest("member@test.local", "wrong", false, null),
                                        "127.0.0.1"))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> {
                            assertThat(e.getErrorCode()).isEqualTo(ErrorCode.LOGIN_FAILED);
                            assertThat(e.getMessage()).isEqualTo("이메일 또는 비밀번호를 확인해 주세요.");
                        });
    }
}
