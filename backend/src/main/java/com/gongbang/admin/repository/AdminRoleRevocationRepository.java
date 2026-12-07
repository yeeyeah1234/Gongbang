package com.gongbang.admin.repository;

import com.gongbang.admin.domain.AdminRoleRevocation;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AdminRoleRevocationRepository extends JpaRepository<AdminRoleRevocation, Long> {
    @Query(
            "select r.id from AdminRoleRevocation r where r.status='PENDING' and r.expiresAt<=:now order by r.id")
    List<Long> expiredIds(
            @Param("now") java.time.LocalDateTime now,
            org.springframework.data.domain.Pageable page);

    // 회원 행 잠금 뒤 최신 커밋의 요청과 표를 함께 읽는다.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select r from AdminRoleRevocation r left join fetch r.votes where r.targetId=:targetId and r.status=:status")
    List<AdminRoleRevocation> findByTargetIdAndStatus(
            @Param("targetId") Long targetId, @Param("status") String status);

    @Query("select r.targetId from AdminRoleRevocation r where r.id=:id")
    Optional<Long> targetId(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AdminRoleRevocation r left join fetch r.votes where r.id=:id")
    Optional<AdminRoleRevocation> lock(@Param("id") Long id);
}
