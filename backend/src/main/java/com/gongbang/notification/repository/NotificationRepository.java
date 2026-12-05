package com.gongbang.notification.repository;

import com.gongbang.notification.domain.Notification;
import com.gongbang.notification.domain.NotificationType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    long countByReceiverIdAndReadFalse(Long receiverId);

    @Query(
            "select n from Notification n where n.receiverId = :receiverId"
                    + " and (:unreadOnly = false or n.read = false)"
                    + " and n.type in :types"
                    + " order by n.createdAt desc, n.id desc")
    Page<Notification> findPage(
            @Param("receiverId") Long receiverId,
            @Param("unreadOnly") boolean unreadOnly,
            @Param("types") Collection<NotificationType> types,
            Pageable pageable);

    /** 행이 아직 없는 첫 댓글도 INSERT의 유일 키 잠금으로 직렬화한다. */
    @Modifying
    @Query(
            value =
                    "insert into notification_group_lock(target_type, target_id) values (:targetType, :targetId) on duplicate key update target_id = target_id",
            nativeQuery = true)
    void lockCommentTarget(
            @Param("targetType") String targetType, @Param("targetId") Long targetId);

    @Query(
            value =
                    "select * from notification where receiver_id = :receiverId and type = :type and target_type = :targetType and target_id = :targetId and is_read = false order by id desc limit 1 for update",
            nativeQuery = true)
    Optional<Notification> findUnreadGroupForUpdate(
            @Param("receiverId") Long receiverId,
            @Param("type") String type,
            @Param("targetType") String targetType,
            @Param("targetId") Long targetId);

    @Modifying
    @Query(
            value =
                    "insert into notification_actor(notification_id, actor_id) values (:notificationId, :actorId) on duplicate key update actor_id = actor_id",
            nativeQuery = true)
    void addActor(@Param("notificationId") Long notificationId, @Param("actorId") Long actorId);

    @Query(
            value =
                    "select actor_id from notification_actor where notification_id = :notificationId for update",
            nativeQuery = true)
    java.util.List<Long> findActorsForUpdate(@Param("notificationId") Long notificationId);

    @org.springframework.data.jpa.repository.Lock(
            jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select n from Notification n where n.id = :id")
    Optional<Notification> findForUpdate(@Param("id") Long id);

    @Modifying
    @Query(
            "update Notification n set n.read = true, n.readAt = :now"
                    + " where n.receiverId = :receiverId and n.read = false")
    int markAllRead(@Param("receiverId") Long receiverId, @Param("now") LocalDateTime now);

    @Modifying
    @Query("delete from Notification n where n.receiverId = :receiverId and n.read = true")
    int deleteRead(@Param("receiverId") Long receiverId);

    /** NOTI-01 ⑥ 30일 지난 알림 삭제 */
    @Modifying
    @Query("delete from Notification n where n.createdAt < :before")
    int deleteOlderThan(@Param("before") LocalDateTime before);

    /** NOTI-03 ⑤: 메일 링크로 들어와 화면을 열면 그 알림은 읽음 */
    @Modifying
    @Query(
            "update Notification n set n.read = true, n.readAt = :now"
                    + " where n.receiverId = :receiverId and n.linkUrl = :linkUrl and n.read = false")
    int markReadByLink(
            @Param("receiverId") Long receiverId,
            @Param("linkUrl") String linkUrl,
            @Param("now") LocalDateTime now);
}
