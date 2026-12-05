-- ADM-02 / #242: 빈 목록에서도 동시에 중복 공지를 만들 수 없도록 고정 잠금 행 제공
CREATE TABLE service_notice_create_lock (
    id TINYINT NOT NULL PRIMARY KEY
) ENGINE=InnoDB;
INSERT INTO service_notice_create_lock(id) VALUES (1);
