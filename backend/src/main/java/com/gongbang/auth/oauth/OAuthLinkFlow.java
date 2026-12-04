package com.gongbang.auth.oauth;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.LoginType;
import com.gongbang.member.service.MemberService;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

/** 로그인한 회원의 명시적 연결 요청만 OAuth state와 같은 세션에 묶는다. */
@Component
public class OAuthLinkFlow implements OAuth2AuthorizationRequestResolver {
    private static final String INTENT = OAuthLinkFlow.class.getName();
    private final DefaultOAuth2AuthorizationRequestResolver delegate;
    private final MemberService members;
    private final OAuthClientConfig.EnabledOAuthProviders providers;

    public OAuthLinkFlow(
            ClientRegistrationRepository repository,
            MemberService members,
            OAuthClientConfig.EnabledOAuthProviders providers) {
        delegate =
                new DefaultOAuth2AuthorizationRequestResolver(repository, "/oauth2/authorization");
        this.members = members;
        this.providers = providers;
    }

    record Intent(Long memberId, String provider, String nonce, Instant expires, String state) {}

    public String start(Long memberId, String provider, HttpServletRequest request) {
        if (!providers.names().contains(provider))
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        var member = members.getActiveMember(memberId);
        if (member.isSuspended()) throw new BusinessException(ErrorCode.UNAUTHORIZED);
        String nonce = UUID.randomUUID().toString();
        request.getSession()
                .setAttribute(
                        INTENT,
                        new Intent(
                                memberId, provider, nonce, Instant.now().plusSeconds(300), null));
        return "/oauth2/authorization/" + provider + "?link=" + nonce;
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request) {
        return bind(request, delegate.resolve(request));
    }

    @Override
    public OAuth2AuthorizationRequest resolve(HttpServletRequest request, String registrationId) {
        return bind(request, delegate.resolve(request, registrationId));
    }

    private OAuth2AuthorizationRequest bind(
            HttpServletRequest request, OAuth2AuthorizationRequest authorization) {
        if (authorization == null) return null;
        var session = request.getSession(false);
        if (request.getParameter("link") == null) {
            if (session != null) session.removeAttribute(INTENT);
            return authorization;
        }
        var intent = session == null ? null : (Intent) session.getAttribute(INTENT);
        String provider = authorization.getAttribute("registration_id");
        if (intent == null
                || intent.state() != null
                || !intent.expires().isAfter(Instant.now())
                || !intent.nonce().equals(request.getParameter("link"))
                || !intent.provider().equals(provider))
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        session.setAttribute(
                INTENT,
                new Intent(
                        intent.memberId(),
                        provider,
                        intent.nonce(),
                        intent.expires(),
                        authorization.getState()));
        return authorization;
    }

    /** null은 일반 로그인. 연결은 인증한 제공자 ID로만 하며 이메일 일치로 계정을 합치지 않는다. */
    public String complete(
            HttpServletRequest request, String provider, Map<String, Object> attributes) {
        var session = request.getSession(false);
        var intent = session == null ? null : (Intent) session.getAttribute(INTENT);
        if (intent == null) return null;
        session.removeAttribute(INTENT);
        if (!intent.expires().isAfter(Instant.now())
                || intent.state() == null
                || !intent.state().equals(request.getParameter("state"))
                || !intent.provider().equals(provider)) return "failed";
        Object id = attributes.get(provider.equals("google") ? "sub" : "id");
        try {
            members.linkSocial(
                    intent.memberId(),
                    provider.equals("google") ? LoginType.GOOGLE : LoginType.KAKAO,
                    id == null ? null : String.valueOf(id));
            return "success";
        } catch (BusinessException e) {
            return "failed";
        }
    }

    public boolean isLink(HttpServletRequest request) {
        return request.getSession(false) != null
                && request.getSession(false).getAttribute(INTENT) != null;
    }
}
