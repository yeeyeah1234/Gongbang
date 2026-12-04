package com.gongbang.notification.service;

import com.gongbang.contest.service.ContestDigestQueryService;
import com.gongbang.member.service.MarketingConsentService;
import com.gongbang.notification.domain.EmailOutbox;
import com.gongbang.notification.domain.SendMode;
import com.gongbang.notification.repository.EmailOutboxRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class NewContestDigestService {
    public static final String MAIL_TYPE = "NEW_CONTEST_DIGEST";
    private final MarketingConsentService consent;
    private final ContestDigestQueryService contests;
    private final EmailOutboxRepository outbox;

    @Value("${app.front-base-url:http://localhost:5173}")
    private String frontBaseUrl;

    @Transactional
    public void enqueue(Long memberId, LocalDate date) {
        var receiver = consent.recipient(memberId);
        if (receiver == null || receiver.interests().isEmpty()) return;
        LocalDateTime at = date.atTime(9, 0);
        if (!outbox.findDigestForUpdate(memberId, at).isEmpty()) return;
        LocalDateTime start = at.minusDays(1);
        if (receiver.agreedAt() == null) return;
        if (receiver.agreedAt().isAfter(start)) start = receiver.agreedAt();
        if (!start.isBefore(at)) return;
        var items = contests.findNew(receiver.interests(), start, at);
        if (items.isEmpty()) return;
        StringBuilder body = new StringBuilder("선택한 관심 분야에 새 공모전이 등록됐어요.\n");
        for (var item : items)
            body.append("\n")
                    .append(item.title())
                    .append("\n")
                    .append(frontBaseUrl)
                    .append("/contests/")
                    .append(item.id())
                    .append("\n");
        body.append("\n선택한 관심 분야의 신규 공모전을 매일 오전 9시에 모아 보내 드립니다.\n[수신 거부 및 설정] ")
                .append(frontBaseUrl)
                .append("/mypage/settings?tab=notification");
        outbox.save(
                new EmailOutbox(
                        memberId,
                        receiver.email(),
                        MAIL_TYPE,
                        false,
                        SendMode.DAILY_9AM,
                        null,
                        "(광고) [공방] 관심 분야 신규 공모전 " + items.size() + "건",
                        body.toString(),
                        at));
    }
}
