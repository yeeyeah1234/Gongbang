package com.gongbang.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.gongbang.member.dto.ApplicantProfile;
import com.gongbang.member.repository.MemberRepository;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ApplicantProfileQueryTest {
    @Mock MemberRepository repository;
    @InjectMocks MemberService service;

    @Test
    void 여러지원자는_중복ID를제거하고_한번에조회한다() {
        var first = new ApplicantProfile(20L, "지원자", "/photo.png", "컴퓨터공학", "Spring 경험");
        var second = new ApplicantProfile(21L, "팀원", null, null, null);
        when(repository.findActiveApplicantProfiles(Set.of(20L, 21L)))
                .thenReturn(List.of(second, first));

        var result = service.getApplicantProfiles(List.of(20L, 21L, 20L));

        assertThat(result).hasSize(2).containsEntry(20L, first).containsEntry(21L, second);
        verify(repository).findActiveApplicantProfiles(Set.of(20L, 21L));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 활성조회에서제외된_탈퇴삭제누락회원은_ID만남긴다() {
        when(repository.findActiveApplicantProfiles(Set.of(20L, 21L, 22L))).thenReturn(List.of());
        var result = service.getApplicantProfiles(List.of(20L, 21L, 22L));
        for (long id : new long[] {20L, 21L, 22L}) {
            assertThat(result.get(id)).isEqualTo(new ApplicantProfile(id, null, null, null, null));
        }
        verify(repository).findActiveApplicantProfiles(Set.of(20L, 21L, 22L));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void 빈요청은_DB를조회하지않는다() {
        assertThat(service.getApplicantProfiles(List.of())).isEmpty();
        assertThat(service.getApplicantProfiles(null)).isEmpty();
        verifyNoInteractions(repository);
    }
}
