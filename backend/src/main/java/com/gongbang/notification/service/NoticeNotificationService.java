package com.gongbang.notification.service;

import com.gongbang.notification.domain.NotificationType;
import com.gongbang.team.service.TeamMemberService;
import com.gongbang.workspace.notice.event.NoticeCreatedEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NoticeNotificationService {

    private final TeamMemberService teamMemberService;
    private final NotificationService notificationService;
    private final com.gongbang.workspace.notice.repository.NoticeRepository notices;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void send(com.gongbang.workspace.notice.domain.NoticeCreatedEvent event) {
        var notice = notices.findById(event.noticeId()).orElse(null);
        if (notice == null || !notice.getTeamId().equals(event.teamId())) return;
        send(
                new NoticeCreatedEvent(
                        event.teamId(),
                        event.noticeId(),
                        event.authorMemberId(),
                        notice.getTitle(),
                        "/workspaces/" + event.teamId() + "/notice/" + event.noticeId()),
                notice.isRequired()
                        ? NotificationType.NOTICE_REQUIRED
                        : NotificationType.NOTICE_NEW);
    }

    /** 커밋 후 호출되므로 기존 트랜잭션을 재사용하지 않는다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void send(NoticeCreatedEvent event) {
        send(event, NotificationType.NOTICE_NEW);
    }

    private void send(NoticeCreatedEvent event, NotificationType type) {
        for (Long receiverId : teamMemberService.findActiveNonLeaderMemberIds(event.teamId())) {
            // 수신 설정, 탈퇴 회원, 작성자 본인 제외는 공통 send에서 처리한다.
            notificationService.send(
                    receiverId,
                    type,
                    event.memberId(),
                    "NOTICE",
                    event.noticeId(),
                    (type == NotificationType.NOTICE_REQUIRED ? "필수 공지: " : "새 공지: ")
                            + event.title(),
                    event.linkUrl());
        }
    }
}
