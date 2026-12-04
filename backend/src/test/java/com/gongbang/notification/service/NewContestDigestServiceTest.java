package com.gongbang.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.gongbang.contest.service.ContestDigestQueryService;
import com.gongbang.member.service.MarketingConsentService;
import com.gongbang.notification.domain.EmailOutbox;
import com.gongbang.notification.repository.EmailOutboxRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

class NewContestDigestServiceTest {
    private final MarketingConsentService consent = mock(MarketingConsentService.class);
    private final ContestDigestQueryService contests = mock(ContestDigestQueryService.class);
    private final EmailOutboxRepository outbox = mock(EmailOutboxRepository.class);
    private final NewContestDigestService service =
            new NewContestDigestService(consent, contests, outbox);
    private final LocalDate date = LocalDate.of(2026, 12, 5);

    private void eligible() {
        when(consent.recipient(1L))
                .thenReturn(
                        new MarketingConsentService.Recipient(
                                1L,
                                "test@example.test",
                                Set.of(3L),
                                date.minusDays(2).atStartOfDay()));
        ReflectionTestUtils.setField(service, "frontBaseUrl", "https://example.test");
    }

    @Test
    void 미동의_회원은_조회도_발송도_안한다() {
        service.enqueue(1L, date);
        verifyNoInteractions(contests, outbox);
    }

    @Test
    void 관심분야_신규공모전을_한통으로_9시에_예약한다() {
        eligible();
        when(contests.findNew(Set.of(3L), date.minusDays(1).atTime(9, 0), date.atTime(9, 0)))
                .thenReturn(
                        List.of(
                                new ContestDigestQueryService.Item(4L, "새 공모전"),
                                new ContestDigestQueryService.Item(5L, "다른 공모전")));
        service.enqueue(1L, date);
        ArgumentCaptor<EmailOutbox> captured = ArgumentCaptor.forClass(EmailOutbox.class);
        verify(outbox).save(captured.capture());
        assertThat(captured.getValue().getScheduledAt()).isEqualTo(date.atTime(9, 0));
        assertThat(captured.getValue().getBody()).contains("/contests/4", "/contests/5", "수신 거부");
        assertThat(captured.getValue().isSecurity()).isFalse();
    }

    @Test
    void 이미_예약했으면_중복_발송하지_않는다() {
        eligible();
        when(outbox.findDigestForUpdate(1L, date.atTime(9, 0))).thenReturn(List.of(9L));
        service.enqueue(1L, date);
        verifyNoInteractions(contests);
        verify(outbox, never()).save(any());
    }

    @Test
    void 새공모전이_없으면_보내지_않는다() {
        eligible();
        service.enqueue(1L, date);
        verify(outbox, never()).save(any());
    }

    @Test
    void 동의하기_전에_추가된_공모전은_제외한다() {
        when(consent.recipient(1L))
                .thenReturn(
                        new MarketingConsentService.Recipient(
                                1L, "test@example.test", Set.of(3L), date.atTime(8, 0)));
        service.enqueue(1L, date);
        verify(contests).findNew(Set.of(3L), date.atTime(8, 0), date.atTime(9, 0));
    }
}
