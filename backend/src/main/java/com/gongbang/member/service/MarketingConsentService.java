package com.gongbang.member.service;

import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.domain.*;
import com.gongbang.member.repository.MemberRepository;
import com.gongbang.member.repository.TermsAgreementRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MarketingConsentService {
    private final MemberRepository members;
    private final TermsAgreementRepository agreements;

    public record Recipient(Long id, String email, Set<Long> interests, LocalDateTime agreedAt) {}

    @Transactional(readOnly = true)
    public List<Long> candidateIds() {
        return members.findIdsByStatus(MemberStatus.ACTIVE);
    }

    /** 같은 회원의 예약·철회를 직렬화한다. 호출한 트랜잭션이 끝날 때까지 잠금을 유지한다. */
    @Transactional
    public Recipient recipient(Long memberId) {
        if (memberId == null) return null;
        Member member = members.findForRoleUpdate(memberId).orElse(null);
        if (member == null
                || member.getStatus() != MemberStatus.ACTIVE
                || member.getEmail() == null) return null;
        TermsAgreement agreement =
                agreements
                        .findFirstByMemberIdAndTermsTypeOrderByIdDesc(memberId, TermsType.MARKETING)
                        .orElse(null);
        if (agreement == null || !agreement.isAgreed()) return null;
        return new Recipient(
                memberId,
                member.getEmail(),
                Set.copyOf(member.getInterestCategoryIds()),
                agreement.getAgreedAt());
    }

    @Transactional
    public boolean update(Long memberId, boolean agreed) {
        Member member =
                members.findForRoleUpdate(memberId)
                        .orElseThrow(() -> new BusinessException(ErrorCode.MEMBER_NOT_FOUND));
        if (member.getStatus() != MemberStatus.ACTIVE)
            throw new BusinessException(ErrorCode.MEMBER_NOT_FOUND);
        TermsAgreement agreement =
                agreements
                        .findFirstByMemberIdAndTermsTypeOrderByIdDesc(memberId, TermsType.MARKETING)
                        .orElse(null);
        if (agreement == null) {
            agreement =
                    agreements.save(
                            new TermsAgreement(memberId, TermsType.MARKETING, "1.3", agreed));
            agreement.changeConsent(agreed);
        } else if (agreement.isAgreed() != agreed) {
            agreement.changeConsent(agreed);
        }
        return agreed;
    }
}
