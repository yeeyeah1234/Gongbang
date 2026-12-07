package com.gongbang.admin.repository;

import com.gongbang.admin.domain.AdminRoleRevocation;
import jakarta.persistence.LockModeType;
import java.util.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

public interface AdminRoleRevocationRepository extends JpaRepository<AdminRoleRevocation, Long> {
    List<AdminRoleRevocation> findByTargetIdAndStatus(Long targetId, String status);

    @Query("select r.targetId from AdminRoleRevocation r where r.id=:id")
    Optional<Long> targetId(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AdminRoleRevocation r where r.id=:id")
    Optional<AdminRoleRevocation> lock(@Param("id") Long id);
}
