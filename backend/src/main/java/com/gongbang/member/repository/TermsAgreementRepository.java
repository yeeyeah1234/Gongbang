package com.gongbang.member.repository;

import com.gongbang.member.domain.TermsAgreement;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TermsAgreementRepository extends JpaRepository<TermsAgreement, Long> {
    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    java.util.Optional<TermsAgreement> findFirstByMemberIdAndTermsTypeOrderByIdDesc(
            Long memberId, com.gongbang.member.domain.TermsType type);
}
