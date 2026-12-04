package com.gongbang.auth.oauth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.auth.jwt.JwtProvider;
import com.gongbang.auth.service.AuthService;
import com.gongbang.auth.service.EmailVerificationService;
import com.gongbang.member.domain.LoginType;
import com.gongbang.member.domain.Member;
import com.gongbang.member.service.MemberService;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class OAuthLinkedLoginTest {
    final MemberService members = mock(MemberService.class);
    final OAuthCodeStore codes = mock(OAuthCodeStore.class);
    final OAuthService service =
            new OAuthService(
                    members,
                    mock(AuthService.class),
                    mock(EmailVerificationService.class),
                    codes,
                    mock(JwtProvider.class));
    final Map<String, Object> attributes =
            Map.of("sub", "google-id", "email", "member@test.local", "email_verified", true);

    @Test
    void linkedGoogleLogsIntoOriginalEmailAccount() {
        var member =
                Member.createSocialMember(
                        LoginType.GOOGLE, "google-id", "member@test.local", "test");
        ReflectionTestUtils.setField(member, "loginType", LoginType.EMAIL);
        ReflectionTestUtils.setField(member, "id", 7L);
        when(members.findBySocialId(LoginType.GOOGLE, "google-id")).thenReturn(Optional.of(member));
        when(codes.save(any())).thenReturn("one-time-code");
        assertThat(service.handleProviderLogin("google", attributes))
                .isEqualTo("code=one-time-code");
        verify(codes)
                .save(new OAuthPending(7L, LoginType.GOOGLE, "google-id", "member@test.local"));
        verify(members, never()).findByEmail(any());
    }

    @Test
    void matchingEmailAloneDoesNotMergeAccounts() {
        var member =
                Member.createSocialMember(LoginType.KAKAO, "kakao-id", "member@test.local", "test");
        when(members.findBySocialId(LoginType.GOOGLE, "google-id")).thenReturn(Optional.empty());
        when(members.findByEmail("member@test.local")).thenReturn(Optional.of(member));
        assertThat(service.handleProviderLogin("google", attributes))
                .startsWith("error=EMAIL_REGISTERED");
        verifyNoInteractions(codes);
    }
}
