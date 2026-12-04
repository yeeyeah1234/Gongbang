-- 작성자 삭제와 관리자 숨김을 구분한다.
ALTER TABLE comment ADD COLUMN hidden_by_admin BOOLEAN NOT NULL DEFAULT FALSE;

-- 기존 데이터는 해당 삭제 시각의 관리자 숨김 이력이 확인되는 경우만 복원한다.
UPDATE comment c
SET c.hidden_by_admin = TRUE
WHERE c.deleted_at IS NOT NULL
  AND EXISTS (
    SELECT 1 FROM admin_activity a
    WHERE a.target_type = 'COMMENT' AND a.target_id = c.id
      AND a.action = 'COMMENT_HIDE' AND a.created_at = c.deleted_at
      AND NOT EXISTS (
        SELECT 1 FROM admin_activity r
        WHERE r.target_type = 'COMMENT' AND r.target_id = c.id
          AND r.action = 'COMMENT_RESTORE' AND r.id > a.id
      )
  );
