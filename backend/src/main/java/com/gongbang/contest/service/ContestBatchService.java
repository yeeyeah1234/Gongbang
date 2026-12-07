package com.gongbang.contest.service;

import com.gongbang.contest.domain.Category;
import com.gongbang.contest.dto.ContestBatchItem;
import com.gongbang.contest.dto.ContestBatchResponse;
import com.gongbang.contest.repository.CategoryRepository;
import com.gongbang.global.error.ErrorCode;
import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.global.validation.UrlPolicy;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ContestBatchService {

    private final CategoryRepository categoryRepository;
    private final ContestBatchItemWriter itemWriter;

    private record PreparedItem(ContestBatchItem item, Category category) {}

    public ContestBatchResponse upsert(Iterable<ContestBatchItem> items) {
        // 쓰기 전에 배치 전체의 URL·분야 코드를 먼저 검증해, 잘못된 배치가 일부만 저장되지 않게 한다
        List<PreparedItem> prepared = new ArrayList<>();
        for (ContestBatchItem raw : items) {
            // #120 공통 URL 정책: 대소문자 무관 http(s) + 호스트 필수, 빈 값은 null. 어기면 INVALID_INPUT
            // 상세 본문(HTML)도 서버 저장 시점에 허용 태그·속성만 남긴다 (AGENTS.md 9장)
            ContestBatchItem item =
                    raw.withHomepageUrl(UrlPolicy.validateOrNull(raw.homepageUrl()))
                            .withDescription(
                                    ContestDescriptionSanitizer.sanitize(
                                            raw.description(), raw.sourceUrl()));
            Category category =
                    categoryRepository
                            .findByCode(item.categoryCode())
                            .orElseThrow(
                                    () ->
                                            new BusinessException(
                                                    ErrorCode.INVALID_INPUT,
                                                    "존재하지 않는 categoryCode입니다: "
                                                            + item.categoryCode()));
            prepared.add(new PreparedItem(item, category));
        }

        int created = 0;
        int updated = 0;
        int deadlineChanged = 0;

        for (PreparedItem entry : prepared) {
            ContestBatchItemWriter.Outcome outcome =
                    upsertWithRetry(entry.item(), entry.category());
            switch (outcome) {
                case CREATED -> created++;
                case UPDATED -> updated++;
                case DEADLINE_CHANGED -> {
                    updated++;
                    deadlineChanged++;
                }
            }
        }

        return new ContestBatchResponse(created, updated, deadlineChanged);
    }

    /** #246: 같은 새 공모전이 동시에 들어와 UNIQUE 충돌이 나면 커밋된 행을 다시 읽어 갱신한다. */
    private ContestBatchItemWriter.Outcome upsertWithRetry(
            ContestBatchItem item, Category category) {
        try {
            return itemWriter.upsertOne(item, category);
        } catch (DataIntegrityViolationException duplicate) {
            return itemWriter.upsertOne(item, category);
        }
    }
}
