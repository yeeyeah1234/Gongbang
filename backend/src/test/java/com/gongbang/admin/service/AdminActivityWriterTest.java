package com.gongbang.admin.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.gongbang.admin.domain.AdminActivity;
import com.gongbang.admin.repository.AdminActivityRepository;
import com.gongbang.member.service.SeniorAdminAccessService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AdminActivityWriterTest {
    @Test
    void seniorVisibilityIsStoredAtWriteTime() {
        var repo = mock(AdminActivityRepository.class);
        var access = mock(SeniorAdminAccessService.class);
        var writer = new AdminActivityWriter(repo, access);
        when(access.isSeniorAdmin(1L)).thenReturn(true);
        writer.record(1L, "UNSUSPEND", "MEMBER", 2L, "reviewed");
        writer.record(3L, "WARN", "MEMBER", 4L, "reason");
        var captor = ArgumentCaptor.forClass(AdminActivity.class);
        verify(repo, times(2)).save(captor.capture());
        assertThat(captor.getAllValues())
                .extracting(AdminActivity::isSeniorOnly)
                .containsExactly(true, false);
    }
}
