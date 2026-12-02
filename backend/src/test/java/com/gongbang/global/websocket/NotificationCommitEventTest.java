package com.gongbang.global.websocket;

import static org.mockito.Mockito.*;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

class NotificationCommitEventTest {
    @Configuration
    @EnableTransactionManagement
    static class Config {}

    // DB 대신 트랜잭션 경계만 제공한다. 실제 Spring 이벤트 등록·AFTER_COMMIT 전달을 검증한다.
    static class TestTransactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object tx, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }

    @Test
    void 알림신호는_커밋후에만_본인채널로전송하고_롤백하면전송하지않는다() {
        var messaging = mock(SimpMessagingTemplate.class);
        try (var context = new AnnotationConfigApplicationContext()) {
            context.register(Config.class);
            context.registerBean(SimpMessagingTemplate.class, () -> messaging);
            context.register(UserEventPublisher.class, StompAfterCommitEventListener.class);
            context.refresh();
            var publisher = context.getBean(UserEventPublisher.class);
            var tx = new TransactionTemplate(new TestTransactions());
            tx.executeWithoutResult(
                    status -> {
                        publisher.publish(
                                2L, "NOTIFICATION_CREATED", Map.of("notificationId", 101L));
                        verifyNoInteractions(messaging);
                    });
            verify(messaging)
                    .convertAndSend(
                            eq("/sub/members/2/events"),
                            argThat(
                                    (Object value) ->
                                            value instanceof UserEventMessage message
                                                    && message.type().equals("NOTIFICATION_CREATED")
                                                    && message.payload()
                                                            .equals(
                                                                    Map.of(
                                                                            "notificationId",
                                                                            101L))));
            clearInvocations(messaging);
            tx.executeWithoutResult(
                    status -> {
                        publisher.publish(
                                2L, "NOTIFICATION_CREATED", Map.of("notificationId", 101L));
                        status.setRollbackOnly();
                    });
            verifyNoInteractions(messaging);
        }
    }
}
