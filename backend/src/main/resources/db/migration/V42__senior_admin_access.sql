-- ADMIN 역할은 유지한다. 총관리자 여부는 회원 ID에 귀속되어 닉네임 변경으로 이전되지 않는다.
ALTER TABLE member ADD COLUMN senior_admin BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE admin_activity ADD COLUMN senior_only BOOLEAN NOT NULL DEFAULT FALSE;

-- 사용자가 지정한 기존 다섯 계정만 최초 지정한다. ID와 이름이 모두 일치하는 관리자에 한정한다.
-- 불일치 계정은 자동 승격하지 않는다. 배포 시 지정 결과를 확인한다.
UPDATE member SET senior_admin = TRUE
WHERE role = 'ADMIN' AND status = 'ACTIVE' AND (
    (id = 1 AND BINARY nickname = BINARY '김건우') OR
    (id = 2 AND BINARY nickname = BINARY '천안사과농장') OR
    (id = 3 AND BINARY nickname = BINARY '규선짱짱맨02') OR
    (id = 4 AND BINARY nickname = BINARY '짭두자리') OR
    (id = 5 AND BINARY nickname = BINARY '상현')
);

-- 지정된 총관리자의 과거 활동도 일반관리자 로그에서 제외한다.
UPDATE admin_activity a JOIN member m ON m.id = a.actor_id
SET a.senior_only = TRUE WHERE m.senior_admin = TRUE;
