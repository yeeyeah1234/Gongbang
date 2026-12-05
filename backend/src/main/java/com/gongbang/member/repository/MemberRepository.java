package com.gongbang.member.repository;

import com.gongbang.member.domain.Member;
import com.gongbang.member.domain.MemberRole;
import com.gongbang.member.domain.MemberStatus;
import com.gongbang.member.dto.ApplicantProfile;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MemberRepository extends JpaRepository<Member, Long> {

    /** 공개 프로필 필드만 한 쿼리로 읽고 탈퇴·삭제 회원의 정보는 제외한다. */
    @Query(
            "select new com.gongbang.member.dto.ApplicantProfile(m.id, m.nickname, m.profileImageUrl, m.major, m.bio)"
                    + " from Member m where m.id in :ids and m.status = com.gongbang.member.domain.MemberStatus.ACTIVE")
    List<ApplicantProfile> findActiveApplicantProfiles(@Param("ids") Collection<Long> ids);

    /** 가입은 상태만 확인한다. FK 공유 잠금과 호환되며 탈퇴의 배타 잠금은 계속 막는다 (#191). */
    @Query(
            value = "SELECT status FROM member WHERE id IN (:ids) ORDER BY id FOR SHARE",
            nativeQuery = true)
    List<String> findStatusesForShare(@Param("ids") Collection<Long> ids);

    Optional<Member> findByEmail(String email);

    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.email = :email")
    Optional<Member> findByEmailForUpdate(@Param("email") String email);

    List<Member> findByRoleAndStatus(MemberRole role, MemberStatus status);

    @Query(
            "select m from Member m where m.status = com.gongbang.member.domain.MemberStatus.ACTIVE and (lower(m.email) like lower(concat('%', :keyword, '%')) or lower(m.nickname) like lower(concat('%', :keyword, '%')))")
    org.springframework.data.domain.Page<Member> searchActiveForAdmin(
            @Param("keyword") String keyword, org.springframework.data.domain.Pageable pageable);

    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Member m where m.id = :id")
    Optional<Member> findForRoleUpdate(@Param("id") Long id);

    Optional<Member> findByNickname(String nickname);

    @Query(
            "select m.id from Member m where m.status = com.gongbang.member.domain.MemberStatus.ACTIVE and locate(lower(:keyword), lower(m.nickname)) > 0 order by case when lower(m.nickname) = lower(:keyword) then 0 else 1 end, m.id")
    List<Long> findActiveIdsByNicknameContaining(
            @Param("keyword") String keyword, org.springframework.data.domain.Pageable pageable);

    Optional<Member> findByKakaoId(String kakaoId);

    Optional<Member> findByGoogleId(String googleId);

    boolean existsByNickname(String nickname);

    @Query(
            value = "select count(*) from blocked_nickname where nickname = :nickname",
            nativeQuery = true)
    long countBlockedNickname(@Param("nickname") String nickname);

    @org.springframework.data.jpa.repository.Modifying
    @Query(
            value =
                    "insert into blocked_nickname(nickname) values (:nickname) on duplicate key update nickname = nickname",
            nativeQuery = true)
    void blockNickname(@Param("nickname") String nickname);

    List<Member> findByStatusAndWithdrawnAtBefore(MemberStatus status, LocalDateTime before);

    @Query("select m.id from Member m where m.status = :status")
    List<Long> findIdsByStatus(@Param("status") MemberStatus status);

    /**
     * 관심 분야 코드 → category.id. category는 최규선 담당 테이블이라 값만 읽는다. TODO(확인 필요): contest 도메인에 code→id 조회
     * service가 생기면 그걸 부르도록 바꾼다 (AGENTS 3).
     */
    @Query(value = "select id from category where code in (:codes)", nativeQuery = true)
    List<Long> findCategoryIdsByCodes(@Param("codes") Collection<String> codes);

    @Query(
            value = "select code from category where id in (:ids) order by sort_order",
            nativeQuery = true)
    List<String> findCategoryCodesByIds(@Param("ids") Collection<Long> ids);
}
