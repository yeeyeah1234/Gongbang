package com.gongbang.notification.service;

import com.gongbang.notification.domain.NotificationType;
import com.gongbang.team.service.TeamMemberKickedEvent;
import com.gongbang.team.service.TeamMemberService;
import com.gongbang.team.service.TeamService;
import com.gongbang.workspace.calendar.domain.CalendarEventChangeType;
import com.gongbang.workspace.calendar.domain.CalendarEventChangedEvent;
import com.gongbang.workspace.calendar.service.CalendarService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** NET-06 강퇴·CAL-04 일정 추가의 사이트 알림. 기존 시작 전 예약 알림과 별개다. */
@Service
@RequiredArgsConstructor
public class WorkspaceActivityNotificationService {
    private final NotificationService notifications;
    private final TeamService teams;
    private final TeamMemberService members;
    private final CalendarService calendar;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void kicked(TeamMemberKickedEvent event) {
        notifications.send(
                event.memberId(),
                NotificationType.TEAM_KICKED,
                null,
                "TEAM",
                event.teamId(),
                "‘" + teams.getTeamName(event.teamId()) + "’ 팀에서 강제 퇴장되었어요",
                "/workspaces");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void calendarCreated(CalendarEventChangedEvent changed) {
        if (changed.type() != CalendarEventChangeType.CREATED) return;
        var event = calendar.findForReminder(changed.eventId()).orElse(null);
        if (event == null || event.isAuto() || teams.isDeleted(event.getTeamId())) return;
        for (Long receiver : members.findActiveMemberIds(event.getTeamId())) {
            notifications.send(
                    receiver,
                    NotificationType.EVENT_CREATED,
                    event.getCreatedBy(),
                    "EVENT",
                    changed.eventId(),
                    "새 일정: " + event.getTitle(),
                    "/workspaces/" + event.getTeamId() + "/calendar");
        }
    }
}
