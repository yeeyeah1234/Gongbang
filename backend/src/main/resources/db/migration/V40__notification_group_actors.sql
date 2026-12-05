-- NOTI-04 ④ / #241: 대상 글별 생성 잠금과 서로 다른 작성자 기록
CREATE TABLE notification_group_lock (
    target_type VARCHAR(20) NOT NULL,
    target_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (target_type, target_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notification_actor (
    notification_id BIGINT UNSIGNED NOT NULL,
    actor_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (notification_id, actor_id),
    CONSTRAINT fk_notification_actor_group FOREIGN KEY (notification_id)
        REFERENCES notification(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO notification_actor(notification_id, actor_id)
SELECT id, actor_id FROM notification
WHERE type IN ('COMMENT', 'REPLY') AND target_type IN ('POST', 'BOARD_POST')
    AND actor_id IS NOT NULL;

CREATE INDEX idx_notification_group ON notification(receiver_id, type, target_type, target_id, is_read, id);
