package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class EmailOutboxServiceTest {

    @Test
    void 밤_10시부터_오전_8시까지_생긴_메일은_오전_8시에_보낸다() {
        assertThat(EmailOutboxService.avoidNight(LocalDateTime.of(2026, 11, 16, 23, 10)))
                .isEqualTo(LocalDateTime.of(2026, 11, 17, 8, 0));
        assertThat(EmailOutboxService.avoidNight(LocalDateTime.of(2026, 11, 16, 3, 0)))
                .isEqualTo(LocalDateTime.of(2026, 11, 16, 8, 0));
        assertThat(EmailOutboxService.avoidNight(LocalDateTime.of(2026, 11, 16, 14, 0)))
                .isEqualTo(LocalDateTime.of(2026, 11, 16, 14, 0));
    }

    @Test
    void ineligibleVerificationMailIsStoredCanceledAndNeverSentInline() {
        var repo =
                org.mockito.Mockito.mock(
                        com.gongbang.notification.repository.EmailOutboxRepository.class);
        var dispatcher = org.mockito.Mockito.mock(EmailDispatcher.class);
        var service = new EmailOutboxService(repo, dispatcher);
        service.enqueueVerificationCode("test@example.com", "123456", LocalDateTime.now(), false);
        var mail =
                org.mockito.ArgumentCaptor.forClass(
                        com.gongbang.notification.domain.EmailOutbox.class);
        org.mockito.Mockito.verify(repo).save(mail.capture());
        assertThat(mail.getValue().getStatus())
                .isEqualTo(com.gongbang.notification.domain.EmailOutbox.Status.CANCELED);
        org.mockito.Mockito.verifyNoInteractions(dispatcher);
    }
}
