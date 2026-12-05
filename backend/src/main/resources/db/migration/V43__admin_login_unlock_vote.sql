ALTER TABLE member ADD COLUMN login_restriction_version BIGINT NOT NULL DEFAULT 0;

CREATE TABLE admin_login_unlock (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT PRIMARY KEY,
    target_id BIGINT UNSIGNED NOT NULL,
    restriction_version BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    created_at DATETIME(6) NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    CONSTRAINT uq_admin_unlock_cycle UNIQUE (target_id, restriction_version),
    CONSTRAINT fk_admin_unlock_member FOREIGN KEY (target_id) REFERENCES member(id)
);
CREATE TABLE admin_login_unlock_vote (
    request_id BIGINT UNSIGNED NOT NULL,
    member_id BIGINT UNSIGNED NOT NULL,
    decision VARCHAR(10) NOT NULL,
    PRIMARY KEY (request_id, member_id),
    CONSTRAINT fk_admin_unlock_vote_request FOREIGN KEY (request_id) REFERENCES admin_login_unlock(id)
);
