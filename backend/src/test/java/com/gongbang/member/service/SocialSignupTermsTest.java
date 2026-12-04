package com.gongbang.member.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.auth.dto.TermsItem;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.LoginType;
import com.gongbang.member.domain.TermsAgreement;
import com.gongbang.member.domain.TermsType;
import com.gongbang.member.repository.*;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

class SocialSignupTermsTest {
    private final MemberRepository members = mock(MemberRepository.class);
    private final TermsAgreementRepository agreements = mock(TermsAgreementRepository.class);
    private final MemberService service =
            new MemberService(
                    members,
                    agreements,
                    mock(CareerRepository.class),
                    mock(CertificateRepository.class),
                    mock(AwardRepository.class),
                    mock(BookmarkRepository.class),
                    mock(VerificationRequestRepository.class));

    @ParameterizedTest
    @EnumSource(
            value = LoginType.class,
            names = {"KAKAO", "GOOGLE"})
    void 소셜가입도_필수약관_누락이나_미동의를_차단한다(LoginType provider) {
        for (List<TermsItem> terms :
                List.of(
                        List.<TermsItem>of(),
                        List.of(
                                new TermsItem(TermsType.SERVICE, "1.2", true),
                                new TermsItem(TermsType.PRIVACY, "1.2", false)))) {
            assertThatThrownBy(
                            () ->
                                    service.createSocialMember(
                                            provider,
                                            "provider-id",
                                            "test@example.test",
                                            "회원",
                                            terms,
                                            List.of("IT")))
                    .isInstanceOfSatisfying(
                            BusinessException.class,
                            e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TERMS_REQUIRED));
        }
        verifyNoInteractions(members, agreements);
    }

    @ParameterizedTest
    @EnumSource(
            value = LoginType.class,
            names = {"KAKAO", "GOOGLE"})
    void 마케팅_미동의여도_가입하고_동의내용을_저장한다(LoginType provider) {
        when(members.findCategoryIdsByCodes(java.util.Set.of("IT"))).thenReturn(List.of(1L));
        var terms =
                List.of(
                        new TermsItem(TermsType.SERVICE, "1.2", true),
                        new TermsItem(TermsType.PRIVACY, "1.2", true),
                        new TermsItem(TermsType.MARKETING, "1.2", false));
        var member =
                service.createSocialMember(
                        provider, "provider-id", "test@example.test", "회원", terms, List.of("IT"));
        assertThat(member.getLoginType()).isEqualTo(provider);
        var saved = ArgumentCaptor.forClass(TermsAgreement.class);
        verify(agreements, times(3)).save(saved.capture());
        assertThat(saved.getAllValues())
                .filteredOn(t -> t.getTermsType() == TermsType.MARKETING)
                .allMatch(t -> !t.isAgreed());
    }
}
