package com.gongbang.member.service;

import com.gongbang.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SeniorAdminAccessService {
    private final MemberRepository members;

    @Transactional(readOnly = true)
    public boolean isSeniorAdmin(Long id) {
        return id != null
                && members.findById(id)
                        .filter(
                                m ->
                                        m.isActive()
                                                && m.isAdmin()
                                                && m.isSeniorAdmin()
                                                && !m.isSuspended())
                        .isPresent();
    }
}
