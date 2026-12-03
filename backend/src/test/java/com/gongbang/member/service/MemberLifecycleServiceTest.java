package com.gongbang.member.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.global.error.exception.BusinessException;
import com.gongbang.member.repository.MemberRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.Test;

class MemberLifecycleServiceTest {
    final MemberRepository members = mock(MemberRepository.class);
    final MemberLifecycleService service =
            new MemberLifecycleService(members, mock(EntityManager.class));

    @Test
    void 중복제거하고_ID순서대로_공유잠금조회한다() {
        when(members.findStatusesForShare(List.of(1L, 2L))).thenReturn(List.of("ACTIVE", "ACTIVE"));
        service.lockActiveMembers(List.of(2L, 1L, 2L));
        verify(members).findStatusesForShare(List.of(1L, 2L));
    }

    @Test
    void 탈퇴삭제누락회원은_공유잠금에서도_가입할수없다() {
        for (var statuses :
                List.of(
                        List.of("ACTIVE", "WITHDRAWN"),
                        List.of("ACTIVE", "DELETED"),
                        List.of("ACTIVE"))) {
            when(members.findStatusesForShare(List.of(1L, 2L))).thenReturn(statuses);
            assertThatThrownBy(() -> service.lockActiveMembers(List.of(1L, 2L)))
                    .isInstanceOf(BusinessException.class)
                    .hasMessage("탈퇴한 회원이 포함되어 있어 팀에 참여할 수 없어요.");
        }
    }

    @Test
    void 빈목록은_조회하지않는다() {
        service.lockActiveMembers(List.of());
        verifyNoInteractions(members);
    }
}
