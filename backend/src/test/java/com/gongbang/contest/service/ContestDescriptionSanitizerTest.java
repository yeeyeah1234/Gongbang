package com.gongbang.contest.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ContestDescriptionSanitizerTest {

    private static final String BASE_URL = "https://www.wevity.com/?c=find&s=1&gbn=view&ix=1";

    @Test
    @DisplayName("script·style·iframe·svg 태그는 내용까지 통째로 지운다")
    void 위험한_태그는_내용까지_지운다() {
        String html =
                "<p>안내</p>"
                        + "<script>alert(1)</script>"
                        + "<style>p{color:red}</style>"
                        + "<iframe src=\"https://evil.example\">fallback</iframe>"
                        + "<svg onload=\"alert(1)\"><circle/></svg>";

        assertThat(ContestDescriptionSanitizer.sanitize(html, BASE_URL)).isEqualTo("<p>안내</p>");
    }

    @Test
    @DisplayName("이벤트 속성과 인라인 style 속성은 제거하고 안전한 본문 태그는 유지한다")
    void 이벤트_속성과_style은_지운다() {
        String html =
                "<div onclick=\"alert(1)\" style=\"color:red\" class=\"x\">"
                        + "<p>내용</p>"
                        + "<table><tr><td colspan=\"2\" rowspan=\"1\" style=\"width:100%\">표</td></tr></table>"
                        + "</div>";

        assertThat(ContestDescriptionSanitizer.sanitize(html, BASE_URL))
                .isEqualTo(
                        "<div><p>내용</p><table><tbody><tr><td colspan=\"2\" rowspan=\"1\">표</td></tr></tbody></table></div>");
    }

    @Test
    @DisplayName("javascript 링크는 제거하고 http(s) 링크와 상대 경로 이미지는 절대 주소로 남긴다")
    void 안전하지_않은_URL은_제거하고_안전한_URL만_남긴다() {
        String html =
                "<a href=\"javascript:alert(1)\">나쁜 링크</a>"
                        + "<a href=\"https://forms.gle/abc\" target=\"_blank\">신청</a>"
                        + "<img src=\"/upload/poster.jpg\" alt=\"포스터\" onerror=\"alert(1)\">"
                        + "<img src=\"javascript:alert(1)\" alt=\"악성\">"
                        + "<img src=\"data:image/svg+xml,<svg/>\" alt=\"데이터\">";

        assertThat(ContestDescriptionSanitizer.sanitize(html, BASE_URL))
                .isEqualTo(
                        "<a>나쁜 링크</a>"
                                + "<a href=\"https://forms.gle/abc\">신청</a>"
                                + "<img src=\"https://www.wevity.com/upload/poster.jpg\" alt=\"포스터\">");
    }

    @Test
    @DisplayName("허용 목록에 없는 일반 태그는 태그만 벗기고 텍스트를 남기며 HTML 주석은 지운다")
    void 비허용_일반_태그는_텍스트만_남기고_주석은_지운다() {
        String html = "<font color=\"red\">빨간 글자</font><p>a<!-- <script>x</script> -->b</p>";

        assertThat(ContestDescriptionSanitizer.sanitize(html, BASE_URL))
                .isEqualTo("빨간 글자<p>ab</p>");
    }

    @Test
    @DisplayName("null과 빈 문자열은 그대로 돌려준다")
    void null과_빈_문자열_처리() {
        assertThat(ContestDescriptionSanitizer.sanitize(null, BASE_URL)).isNull();
        assertThat(ContestDescriptionSanitizer.sanitize("", BASE_URL)).isEmpty();
    }
}
