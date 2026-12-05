package com.gongbang.notification.repository;

import com.gongbang.notification.domain.ServiceNotice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ServiceNoticeRepository extends JpaRepository<ServiceNotice, Long> {
    @org.springframework.data.jpa.repository.Query(
            value = "select id from service_notice_create_lock where id = 1 for update",
            nativeQuery = true)
    int lockCreation();

    @org.springframework.data.jpa.repository.Query(
            value =
                    "select id from service_notice where deleted_at is null and binary title = binary :title and binary content = binary :content and policy_change = :policyChange and (email_queued_at is not null) = :sendEmail and created_at >= :since order by id desc limit 1 for update",
            nativeQuery = true)
    java.util.Optional<Long> findRecentDuplicate(
            @org.springframework.data.repository.query.Param("title") String title,
            @org.springframework.data.repository.query.Param("content") String content,
            @org.springframework.data.repository.query.Param("policyChange") boolean policyChange,
            @org.springframework.data.repository.query.Param("sendEmail") boolean sendEmail,
            @org.springframework.data.repository.query.Param("since")
                    java.time.LocalDateTime since);

    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select n from ServiceNotice n where n.id=:id")
    java.util.Optional<ServiceNotice> findForUpdate(
            @org.springframework.data.repository.query.Param("id") Long id);
}
