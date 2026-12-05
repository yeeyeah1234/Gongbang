package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.gongbang.member.domain.Member;
import com.gongbang.member.service.MemberService;
import com.gongbang.notification.domain.Notification;
import com.gongbang.notification.domain.NotificationType;
import com.gongbang.notification.repository.NotificationRepository;
import com.gongbang.notification.repository.NotificationSettingRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NotificationServiceTest {

    private final NotificationRepository notificationRepository =
            mock(NotificationRepository.class);
    private final MemberService memberService = mock(MemberService.class);
    private final com.gongbang.global.websocket.UserEventPublisher userEvents =
            mock(com.gongbang.global.websocket.UserEventPublisher.class);
    private final NotificationSettingRepository settings =
            mock(NotificationSettingRepository.class);
    private final NotificationService service =
            new NotificationService(
                    notificationRepository,
                    settings,
                    memberService,
                    mock(EmailOutboxService.class),
                    userEvents);

    @Test
    void 탈퇴한_회원에게는_예외_없이_알림을_건너뛴다() {
        when(memberService.findActiveMember(2L)).thenReturn(Optional.empty());

        var result =
                service.send(
                        2L, NotificationType.values()[0], 1L, "APPLICATION", 10L, "알림", "/posts/1");

        assertThat(result).isEmpty();
        // 예외를 던지는 조회를 부르면 부르는 쪽 트랜잭션이 rollback-only가 된다
        verify(memberService, never()).getActiveMember(any());
        verify(notificationRepository, never()).save(any());
        org.mockito.Mockito.verifyNoInteractions(userEvents);
    }

    @Test
    void 본인이처리한_신고결과는_자기알림도_저장한다() {
        when(memberService.findActiveMember(1L)).thenReturn(Optional.of(mock(Member.class)));
        when(notificationRepository.save(any(Notification.class)))
                .thenAnswer(
                        i -> {
                            Notification saved = i.getArgument(0);
                            org.springframework.test.util.ReflectionTestUtils.setField(
                                    saved, "id", 101L);
                            return saved;
                        });
        var result =
                service.send(
                        1L,
                        NotificationType.REPORT_RESULT,
                        1L,
                        "REPORT",
                        8L,
                        "신고 #8이 기각되었어요",
                        "/notifications");
        assertThat(result).isPresent();
        assertThat(result.orElseThrow().getReceiverId()).isEqualTo(1L);
        verify(notificationRepository).save(any(Notification.class));
        verify(userEvents)
                .publish(1L, "NOTIFICATION_CREATED", java.util.Map.of("notificationId", 101L));
    }

    @Test
    void 일정추가등_일반알림은_본인에게_발송하지않는다() {
        assertThat(
                        service.send(
                                1L,
                                NotificationType.EVENT_CREATED,
                                1L,
                                "EVENT",
                                8L,
                                "새 일정",
                                "/workspaces/1/calendar"))
                .isEmpty();
        verify(notificationRepository, never()).save(any());
        org.mockito.Mockito.verifyNoInteractions(userEvents);
    }

    @Test
    void 사이트알림을끄면_실시간신호도_보내지않는다() {
        when(memberService.findActiveMember(2L)).thenReturn(Optional.of(mock(Member.class)));
        var setting =
                new com.gongbang.notification.domain.NotificationSetting(
                        2L, com.gongbang.notification.domain.SettingType.WORKSPACE);
        setting.change(false, false);
        when(settings.findById(any())).thenReturn(Optional.of(setting));
        assertThat(
                        service.send(
                                2L,
                                NotificationType.EVENT_CREATED,
                                1L,
                                "EVENT",
                                8L,
                                "새 일정",
                                "/workspaces/1/calendar"))
                .isEmpty();
        org.mockito.Mockito.verifyNoInteractions(userEvents);
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void 기존댓글알림을합쳐도_목록갱신신호를보낸다() {
        when(memberService.findActiveMember(2L)).thenReturn(Optional.of(mock(Member.class)));
        var existing =
                new Notification(
                        2L,
                        NotificationType.COMMENT,
                        3L,
                        "POST",
                        8L,
                        "댓글",
                        "/posts/8",
                        java.time.LocalDateTime.now());
        org.springframework.test.util.ReflectionTestUtils.setField(existing, "id", 202L);
        when(notificationRepository.findUnreadGroupForUpdate(2L, "COMMENT", "POST", 8L))
                .thenReturn(Optional.of(existing));
        when(notificationRepository.findActorsForUpdate(202L))
                .thenReturn(java.util.List.of(3L, 1L));
        service.send(2L, NotificationType.COMMENT, 1L, "POST", 8L, "댓글", "/posts/8");
        assertThat(existing.getGroupCount()).isEqualTo(2);
        verify(userEvents)
                .publish(2L, "NOTIFICATION_CREATED", java.util.Map.of("notificationId", 202L));
        verify(notificationRepository, never()).save(any());
    }
}
