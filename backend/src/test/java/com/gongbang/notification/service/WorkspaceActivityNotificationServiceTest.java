package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.gongbang.member.domain.Member;
import com.gongbang.member.service.MemberService;
import com.gongbang.notification.domain.*;
import com.gongbang.notification.repository.NotificationRepository;
import com.gongbang.notification.repository.NotificationSettingRepository;
import com.gongbang.team.service.TeamMemberKickedEvent;
import com.gongbang.team.service.TeamMemberService;
import com.gongbang.team.service.TeamService;
import com.gongbang.workspace.calendar.domain.*;
import com.gongbang.workspace.calendar.service.CalendarService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorkspaceActivityNotificationServiceTest {
    final NotificationRepository repository = mock(NotificationRepository.class);
    final NotificationSettingRepository settings = mock(NotificationSettingRepository.class);
    final MemberService memberLookup = mock(MemberService.class);
    final EmailOutboxService emails = mock(EmailOutboxService.class);
    final TeamService teams = mock(TeamService.class);
    final TeamMemberService members = mock(TeamMemberService.class);
    final CalendarService calendar = mock(CalendarService.class);
    final WorkspaceActivityNotificationService service =
            new WorkspaceActivityNotificationService(
                    new NotificationService(
                            repository,
                            settings,
                            memberLookup,
                            emails,
                            mock(com.gongbang.global.websocket.UserEventPublisher.class)),
                    teams,
                    members,
                    calendar,
                    memberLookup);
    final LocalDateTime start = LocalDateTime.of(2030, 1, 2, 14, 0);

    @BeforeEach
    void setup() {
        when(memberLookup.findActiveMember(any()))
                .thenReturn(
                        Optional.of(Member.createEmailMember("member@example.com", "hash", "회원")));
        when(repository.save(any(Notification.class)))
                .thenAnswer(
                        i -> {
                            Notification saved = i.getArgument(0);
                            org.springframework.test.util.ReflectionTestUtils.setField(
                                    saved, "id", 101L);
                            return saved;
                        });
    }

    CalendarEventChangedEvent changed(CalendarEventChangeType type) {
        return new CalendarEventChangedEvent(1L, 3L, type, start);
    }

    void calendarFixture() {
        when(memberLookup.displayName(2L)).thenReturn("상현");
        when(calendar.findForReminder(3L))
                .thenReturn(
                        Optional.of(
                                CalendarEvent.create(
                                        1L,
                                        2L,
                                        "회의",
                                        start,
                                        start.plusHours(1),
                                        false,
                                        "BLUE",
                                        null)));
        when(members.findActiveMemberIds(1L)).thenReturn(List.of(2L, 4L));
    }

    @Test
    void 일정추가는_작성자를제외한_현재팀원에게_사이트알림만보낸다() {
        calendarFixture();
        service.calendarCreated(changed(CalendarEventChangeType.CREATED));
        var saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getReceiverId()).isEqualTo(4L);
        assertThat(saved.getValue().getType()).isEqualTo(NotificationType.EVENT_CREATED);
        assertThat(saved.getValue().getMessage()).isEqualTo("상현님이 ‘회의’(1월 2일 14:00) 일정을 추가했어요");
        assertThat(saved.getValue().getLinkUrl()).isEqualTo("/workspaces/1/calendar?eventId=3");
        verifyNoInteractions(emails);
    }

    @Test
    void 워크스페이스알림을끄면_일정추가알림을보내지않는다() {
        calendarFixture();
        var setting = new NotificationSetting(4L, SettingType.WORKSPACE);
        setting.change(false, true);
        when(settings.findById(new NotificationSetting.Key(4L, SettingType.WORKSPACE)))
                .thenReturn(Optional.of(setting));
        service.calendarCreated(changed(CalendarEventChangeType.CREATED));
        verifyNoInteractions(repository, emails);
    }

    @Test
    void 종일일정은_시각대신_종일로_안내한다() {
        calendarFixture();
        when(calendar.findForReminder(3L))
                .thenReturn(
                        Optional.of(
                                CalendarEvent.create(
                                        1L,
                                        2L,
                                        "회의",
                                        start.toLocalDate().atStartOfDay(),
                                        start.toLocalDate().atStartOfDay(),
                                        true,
                                        "BLUE",
                                        null)));
        service.calendarCreated(changed(CalendarEventChangeType.CREATED));
        var saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getMessage()).isEqualTo("상현님이 ‘회의’(1월 2일 종일) 일정을 추가했어요");
        assertThat(saved.getValue().getLinkUrl()).isEqualTo("/workspaces/1/calendar?eventId=3");
    }

    @Test
    void 일정수정과삭제는_추가알림을보내지않는다() {
        service.calendarCreated(changed(CalendarEventChangeType.UPDATED));
        service.calendarCreated(changed(CalendarEventChangeType.DELETED));
        verifyNoInteractions(calendar, repository, emails);
    }

    @Test
    void 이미삭제된일정이나팀은_추가알림을보내지않는다() {
        service.calendarCreated(changed(CalendarEventChangeType.CREATED));
        calendarFixture();
        when(teams.isDeleted(1L)).thenReturn(true);
        service.calendarCreated(changed(CalendarEventChangeType.CREATED));
        verifyNoInteractions(repository, emails);
    }

    @Test
    void 강퇴당한회원에게_필수사이트알림을보내고_팀목록으로연결한다() {
        when(teams.getTeamName(1L)).thenReturn("공방팀");
        service.kicked(new TeamMemberKickedEvent(1L, 4L));
        var saved = ArgumentCaptor.forClass(Notification.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getReceiverId()).isEqualTo(4L);
        assertThat(saved.getValue().getType()).isEqualTo(NotificationType.TEAM_KICKED);
        assertThat(saved.getValue().getMessage()).isEqualTo("‘공방팀’ 팀에서 강제 퇴장되었어요");
        assertThat(saved.getValue().getLinkUrl()).isEqualTo("/workspaces");
        verifyNoInteractions(settings, emails, members);
    }
}
