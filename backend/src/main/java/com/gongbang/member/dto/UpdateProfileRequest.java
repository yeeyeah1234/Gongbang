package com.gongbang.member.dto;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.gongbang.member.domain.DesiredRole;
import com.gongbang.member.domain.Grade;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.experimental.Accessors;

/** MY-01 PATCH. 학년 필드 생략은 유지, 명시적인 null은 선택 해제다. */
@Getter
@Accessors(fluent = true)
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY)
public class UpdateProfileRequest {
    private String nickname;
    private String profileImageUrl;
    private Boolean removeProfileImage;

    @Size(max = 50)
    private String bio;

    @Size(max = 50)
    private String school;

    @Size(max = 50)
    private String major;

    private Grade grade;
    private List<String> interestCategoryCodes;
    private List<DesiredRole> desiredRoles;
    private List<String> skillTags;

    @Size(max = 500)
    private String portfolioUrl;

    @JsonIgnore private boolean gradeSpecified;

    @JsonSetter("grade")
    public void setGrade(Grade grade) {
        this.grade = grade;
        this.gradeSpecified = true;
    }
}
