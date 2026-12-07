package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.notification.domain.NotificationType;
import com.gongbang.team.service.TeamMemberService;
import com.gongbang.workspace.notice.domain.Notice;
import com.gongbang.workspace.notice.dto.NoticeCreateRequest;
import com.gongbang.workspace.notice.repository.NoticeRepository;
import com.gongbang.workspace.notice.service.NoticeService;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.*;

class WorkspaceNoticeNotificationTest {
    @Configuration
    @EnableTransactionManagement
    static class Config {}

    // 실제 Spring 이벤트·트랜잭션 동기화 사용. DB 저장소만 대체한다.
    static class Transactions extends AbstractPlatformTransactionManager {
        final List<Integer> propagation = new ArrayList<>();

        static class State {
            boolean active;
        }

        final ThreadLocal<State> current = new ThreadLocal<>();

        @Override
        protected boolean isExistingTransaction(Object tx) {
            return ((State) tx).active;
        }

        @Override
        protected Object doSuspend(Object tx) {
            current.remove();
            return tx;
        }

        @Override
        protected void doResume(Object tx, Object suspended) {
            current.set((State) suspended);
        }

        @Override
        protected void doCleanupAfterCompletion(Object tx) {
            current.remove();
            ((State) tx).active = false;
        }

        @Override
        protected Object doGetTransaction() {
            return current.get() == null ? new State() : current.get();
        }

        @Override
        protected void doBegin(Object tx, TransactionDefinition definition) {
            propagation.add(definition.getPropagationBehavior());
            ((State) tx).active = true;
            current.set((State) tx);
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }

    @Test
    void actualNoticeCreateSendsAfterCommitButNotAfterRollback() {
        var notices = mock(NoticeRepository.class);
        var teams = mock(TeamMemberService.class);
        var notifications = mock(NotificationService.class);
        var tx = new Transactions();
        var saved = Notice.create(10L, 1L, "새 공지", "내용", false);
        ReflectionTestUtils.setField(saved, "id", 20L);
        when(notices.save(any())).thenReturn(saved);
        when(notices.findById(20L)).thenReturn(Optional.of(saved));
        when(teams.findActiveNonLeaderMemberIds(10L)).thenReturn(List.of(2L));

        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Config.class);
            context.registerBean(PlatformTransactionManager.class, () -> tx);
            context.registerBean(NoticeRepository.class, () -> notices);
            context.registerBean(TeamMemberService.class, () -> teams);
            context.registerBean(NotificationService.class, () -> notifications);
            context.register(
                    NoticeService.class,
                    NoticeNotificationService.class,
                    NoticeCreatedListener.class);
            context.refresh();
            var service = context.getBean(NoticeService.class);
            var transaction = new TransactionTemplate(tx);
            transaction.executeWithoutResult(
                    status -> {
                        service.create(1L, 10L, new NoticeCreateRequest("새 공지", "내용", false));
                        verifyNoInteractions(notifications);
                        status.setRollbackOnly();
                    });
            verifyNoInteractions(notifications);
            transaction.executeWithoutResult(
                    status -> {
                        service.create(1L, 10L, new NoticeCreateRequest("새 공지", "내용", false));
                        verifyNoInteractions(notifications);
                    });
            verify(notifications)
                    .send(
                            2L,
                            NotificationType.NOTICE_NEW,
                            1L,
                            "NOTICE",
                            20L,
                            "새 공지: 새 공지",
                            "/workspaces/10/notice/20");
            verifyNoMoreInteractions(notifications);
            assertThat(tx.propagation).contains(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        }
    }
}
