ALTER TABLE member ADD COLUMN admin_role_version BIGINT NOT NULL DEFAULT 0;
CREATE TABLE admin_role_revocation (
 id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
 target_id BIGINT UNSIGNED NOT NULL, requester_id BIGINT UNSIGNED NOT NULL,
 role_version BIGINT NOT NULL, reason VARCHAR(200) NOT NULL, status VARCHAR(20) NOT NULL,
 created_at DATETIME(6) NOT NULL, expires_at DATETIME(6) NOT NULL,
 INDEX idx_admin_revoke_target (target_id, status),
 CONSTRAINT fk_admin_revoke_member FOREIGN KEY (target_id) REFERENCES member(id)
);
CREATE TABLE admin_role_revocation_vote (
 request_id BIGINT UNSIGNED NOT NULL, member_id BIGINT UNSIGNED NOT NULL,
 decision VARCHAR(10) NOT NULL, PRIMARY KEY (request_id,member_id),
 CONSTRAINT fk_admin_revoke_vote FOREIGN KEY (request_id) REFERENCES admin_role_revocation(id)
);
