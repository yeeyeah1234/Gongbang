package com.gongbang.admin.service;

import com.gongbang.admin.repository.AdminRoleRevocationRepository;
import java.time.LocalDateTime;
import java.time.ZoneId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class AdminRoleVoteExpiryScheduler {
    private final AdminRoleRevocationRepository requests;
    private final AdminRoleRevocationService service;

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void expire() {
        var ids =
                requests.expiredIds(
                        LocalDateTime.now(ZoneId.of("Asia/Seoul")), PageRequest.of(0, 50));
        for (Long id : ids) {
            try {
                service.completeExpired(id);
            } catch (RuntimeException ex) {
                log.warn("Could not complete expired admin vote {}", id, ex);
            }
        }
    }
}
