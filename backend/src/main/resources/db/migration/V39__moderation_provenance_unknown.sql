-- 기존 삭제의 원인을 확인할 수 없는 경우 작성자 삭제로 단정하지 않는다.
ALTER TABLE comment MODIFY COLUMN hidden_by_admin BOOLEAN NULL DEFAULT FALSE;
UPDATE comment SET hidden_by_admin = NULL WHERE deleted_at IS NOT NULL AND hidden_by_admin = FALSE;
ALTER TABLE board_post ADD COLUMN hidden_by_admin BOOLEAN NULL DEFAULT FALSE;
UPDATE board_post SET hidden_by_admin = NULL WHERE deleted_at IS NOT NULL;

-- 신고가 실제 적용한 숨김 시각은 감사 로그 시각과 별도로 보존된 근거다.
UPDATE comment c SET hidden_by_admin = TRUE
WHERE c.deleted_at IS NOT NULL AND EXISTS (
 SELECT 1 FROM report r WHERE r.target_type = 'COMMENT' AND r.target_id = c.id
 AND r.status = 'RESOLVED' AND r.action = 'HIDE_COMMENT' AND r.applied_hidden_at = c.deleted_at
);
UPDATE board_post b SET hidden_by_admin = TRUE
WHERE b.deleted_at IS NOT NULL AND EXISTS (
 SELECT 1 FROM report r WHERE r.target_type = 'BOARD_POST' AND r.target_id = b.id
 AND r.status = 'RESOLVED' AND r.action = 'HIDE_BOARD_POST' AND r.applied_hidden_at = b.deleted_at
);
