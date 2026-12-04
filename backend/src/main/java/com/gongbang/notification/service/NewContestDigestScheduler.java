package com.gongbang.notification.service;

import com.gongbang.member.service.MarketingConsentService;
import java.time.LocalDate;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class NewContestDigestScheduler {
    private final MarketingConsentService consent;
    private final NewContestDigestService digest;

    @Scheduled(cron = "0 0 9 * * *", zone = "Asia/Seoul")
    public void enqueueDaily() {
        LocalDate date = LocalDate.now(ZoneId.of("Asia/Seoul"));
        for (Long id : consent.candidateIds()) {
            try {
                digest.enqueue(id, date);
            } catch (RuntimeException e) {
                log.warn("신규 공모전 메일 예약 실패: {}", e.getClass().getSimpleName());
            }
        }
    }
}
