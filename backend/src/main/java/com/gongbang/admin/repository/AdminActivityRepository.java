package com.gongbang.admin.repository;

import com.gongbang.admin.domain.AdminActivity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AdminActivityRepository extends JpaRepository<AdminActivity, Long> {
    @org.springframework.data.jpa.repository.Query(
            "select a from AdminActivity a where (:senior = true or a.seniorOnly = false) and (:action = '' or a.action = :action)")
    Page<AdminActivity> findVisible(
            @org.springframework.data.repository.query.Param("senior") boolean senior,
            @org.springframework.data.repository.query.Param("action") String action,
            Pageable pageable);

    Page<AdminActivity> findByAction(String action, Pageable pageable);
}
