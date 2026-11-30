package com.gongbang.notification.service;

import com.gongbang.team.service.TeamMemberKickedEvent;
import com.gongbang.workspace.calendar.domain.CalendarEventChangedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class WorkspaceActivityNotificationListener {
    private final WorkspaceActivityNotificationService notifications;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void kicked(TeamMemberKickedEvent event) {
        try {
            notifications.kicked(event);
        } catch (RuntimeException e) {
            log.error("강퇴 알림 발송 실패: teamId={}, memberId={}", event.teamId(), event.memberId(), e);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void calendarChanged(CalendarEventChangedEvent event) {
        try {
            notifications.calendarCreated(event);
        } catch (RuntimeException e) {
            log.error("일정 추가 알림 발송 실패: teamId={}, eventId={}", event.teamId(), event.eventId(), e);
        }
    }
}
