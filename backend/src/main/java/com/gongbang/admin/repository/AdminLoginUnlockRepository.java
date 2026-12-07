package com.gongbang.admin.repository;

import com.gongbang.admin.domain.AdminLoginUnlock;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AdminLoginUnlockRepository extends JpaRepository<AdminLoginUnlock, Long> {
    boolean existsByTargetIdAndRestrictionVersion(Long targetId, long version);

    @Query("select r.targetId from AdminLoginUnlock r where r.id = :id")
    Optional<Long> targetId(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AdminLoginUnlock r left join fetch r.votes where r.id = :id")
    Optional<AdminLoginUnlock> lock(@Param("id") Long id);
}
