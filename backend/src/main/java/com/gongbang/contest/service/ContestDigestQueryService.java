package com.gongbang.contest.service;

import com.gongbang.contest.repository.ContestRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ContestDigestQueryService {
    private final ContestRepository repository;

    public record Item(Long id, String title) {}

    @Transactional(readOnly = true)
    public List<Item> findNew(Set<Long> categories, LocalDateTime start, LocalDateTime end) {
        if (categories.isEmpty()) return List.of();
        return repository.findNewForInterests(categories, start, end, end.toLocalDate()).stream()
                .map(c -> new Item(c.getId(), c.getTitle()))
                .toList();
    }
}
