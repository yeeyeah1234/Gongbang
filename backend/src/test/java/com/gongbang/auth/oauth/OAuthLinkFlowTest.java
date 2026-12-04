package com.gongbang.auth.oauth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.LoginType;
import com.gongbang.member.domain.Member;
import com.gongbang.member.service.MemberService;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

class OAuthLinkFlowTest {
    final MemberService members = mock(MemberService.class);
    final OAuthClientConfig.EnabledOAuthProviders providers =
            new OAuthClientConfig()
                    .enabledOAuthProviders(
                            "", "kakao-test", "test-secret", "", "google-test", "test-secret");
    final OAuthLinkFlow flow = new OAuthLinkFlow(providers::get, members, providers);

    MockHttpServletRequest started() {
        when(members.getActiveMember(1L))
                .thenReturn(
                        Member.createSocialMember(LoginType.KAKAO, "old", "a@test.local", "test"));
        var request = new MockHttpServletRequest("GET", "/oauth2/authorization/google");
        request.setServletPath("/oauth2/authorization/google");
        String url = flow.start(1L, "google", request);
        request.setParameter("link", url.substring(url.indexOf("?link=") + 6));
        return request;
    }

    @Test
    void linkRequiresSameSessionStateAndIsOneTime() {
        var request = started();
        var authorization = flow.resolve(request);
        assertThat(authorization).isNotNull();
        request.setParameter("state", authorization.getState());
        assertThat(flow.complete(request, "google", Map.of("sub", "verified-id")))
                .isEqualTo("success");
        verify(members).linkSocial(1L, LoginType.GOOGLE, "verified-id");
        assertThat(flow.complete(request, "google", Map.of("sub", "other"))).isNull();
        verify(members, times(1)).linkSocial(any(), any(), any());
    }

    @Test
    void wrongStateCannotLink() {
        var request = started();
        flow.resolve(request);
        request.setParameter("state", "attacker-state");
        assertThat(flow.complete(request, "google", Map.of("sub", "attacker"))).isEqualTo("failed");
        verify(members, never()).linkSocial(any(), any(), any());
    }

    @Test
    void nonceCannotMoveToAnotherBrowserSession() {
        var request = started();
        request.setSession(new MockHttpSession());
        assertThatThrownBy(() -> flow.resolve(request)).isInstanceOf(BusinessException.class);
        verify(members, never()).linkSocial(any(), any(), any());
    }

    @Test
    void ordinaryLoginClearsLinkIntent() {
        var request = started();
        request.removeParameter("link");
        var authorization = flow.resolve(request);
        request.setParameter("state", authorization.getState());
        assertThat(flow.complete(request, "google", Map.of("sub", "ordinary"))).isNull();
        verify(members, never()).linkSocial(any(), any(), any());
    }

    @Test
    void expiredIntentCannotLink() {
        var request = started();
        var authorization = flow.resolve(request);
        request.setParameter("state", authorization.getState());
        request.getSession()
                .setAttribute(
                        OAuthLinkFlow.class.getName(),
                        new OAuthLinkFlow.Intent(
                                1L,
                                "google",
                                "nonce",
                                java.time.Instant.EPOCH,
                                authorization.getState()));
        assertThat(flow.complete(request, "google", Map.of("sub", "attacker"))).isEqualTo("failed");
        verify(members, never()).linkSocial(any(), any(), any());
    }
}
