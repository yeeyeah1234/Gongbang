package com.gongbang.contest.service;

import com.gongbang.contest.domain.Category;
import com.gongbang.contest.domain.Contest;
import com.gongbang.contest.domain.ContestDeadlineChangedEvent;
import com.gongbang.contest.dto.ContestBatchItem;
import com.gongbang.contest.repository.ContestRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * CRW-01 (#246): 배치 항목 1건을 독립 트랜잭션으로 저장·갱신한다.
 *
 * <p>동일한 새 공모전이 동시에 들어와 uk_contest_source_url 충돌이 나도 해당 항목의 트랜잭션만 롤백하고 호출부가 재시도할 수 있게 분리한다.
 */
@Component
@RequiredArgsConstructor
class ContestBatchItemWriter {

    enum Outcome {
        CREATED,
        UPDATED,
        DEADLINE_CHANGED
    }

    private final ContestRepository contestRepository;
    private final ApplicationEventPublisher eventPublisher;

    // READ_COMMITTED: REPEATABLE READ에서 없는 행 FOR UPDATE 시 간격 잠금(gap lock)으로 교착이 나는 것을 막는다 (#246)
    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    Outcome upsertOne(ContestBatchItem item, Category category) {
        Optional<Contest> existing = contestRepository.findBySourceUrlForUpdate(item.sourceUrl());
        if (existing.isEmpty()) {
            contestRepository.saveAndFlush(Contest.create(item.sourceUrl(), category, item));
            return Outcome.CREATED;
        }

        Contest contest = existing.get();
        boolean deadlineMoved = !contest.getEndDate().equals(item.deadline());
        contest.update(category, item);
        if (deadlineMoved) {
            // CRW-01 ⑦, CAL-06: 연결된 팀의 자동 일정·예약 알림 갱신은 커밋 후에 받아서 처리한다
            eventPublisher.publishEvent(
                    new ContestDeadlineChangedEvent(contest.getId(), contest.getEndDate()));
            return Outcome.DEADLINE_CHANGED;
        }
        return Outcome.UPDATED;
    }
}
