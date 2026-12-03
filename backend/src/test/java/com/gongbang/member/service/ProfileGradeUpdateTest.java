package com.gongbang.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gongbang.member.domain.Grade;
import com.gongbang.member.domain.Member;
import com.gongbang.member.dto.UpdateProfileRequest;
import com.gongbang.member.repository.MemberRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProfileGradeUpdateTest {
    @Mock MemberRepository repository;
    @InjectMocks MemberService service;
    final ObjectMapper mapper = new ObjectMapper();
    Member member;

    @BeforeEach
    void setup() {
        member = Member.createEmailMember("profile@example.com", "hash", "지원자");
        member.updateProfile("지원자", null, null, null, null, Grade.GRADE_3, null);
        when(repository.findForRoleUpdate(1L)).thenReturn(Optional.of(member));
    }

    @Test
    void 학년생략은_기존학년을유지하고_다른필드는수정한다() throws Exception {
        var result =
                service.updateMyProfile(
                        1L, mapper.readValue("{\"bio\":\"새 소개\"}", UpdateProfileRequest.class));
        assertThat(result.grade()).isEqualTo("GRADE_3");
        assertThat(result.bio()).isEqualTo("새 소개");
    }

    @Test
    void 명시적인null은_학년선택을해제한다() throws Exception {
        var result =
                service.updateMyProfile(
                        1L, mapper.readValue("{\"grade\":null}", UpdateProfileRequest.class));
        assertThat(result.grade()).isNull();
        assertThat(member.getGrade()).isNull();
    }

    @Test
    void 학년값을보내면_새학년으로변경한다() throws Exception {
        var result =
                service.updateMyProfile(
                        1L,
                        mapper.readValue("{\"grade\":\"GRADE_4\"}", UpdateProfileRequest.class));
        assertThat(result.grade()).isEqualTo("GRADE_4");
    }
}
