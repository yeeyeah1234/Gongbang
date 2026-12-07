package com.gongbang.contest.service;

import java.net.URI;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

/**
 * CRW-01: 백엔드에서 공모전 상세 본문(HTML)을 저장하기 전에 안전한 태그·속성만 남긴다 (AGENTS.md 9장).
 *
 * <p>크롤러({@code crawler/src/html_sanitizer.py}) 및 프론트 DOMPurify와 같은 허용 목록 정책을 서버 저장 시점에도 적용해, 내부 배치
 * 경로로 악성 HTML이 유입되더라도 DB에 저장되지 않게 한다.
 */
final class ContestDescriptionSanitizer {

    // 내용까지 통째로 지우는 태그 (crawler/src/html_sanitizer.py _DROP_TAGS와 동일)
    private static final String DROP_TAGS_SELECTOR =
            "script, style, iframe, frame, frameset, object, embed, applet, "
                    + "form, input, button, select, textarea, link, meta, base, svg, math, "
                    + "noscript, template";

    private static final Safelist SAFELIST =
            Safelist.none()
                    .addTags(
                            "p",
                            "div",
                            "span",
                            "br",
                            "hr",
                            "b",
                            "strong",
                            "i",
                            "em",
                            "u",
                            "s",
                            "strike",
                            "sub",
                            "sup",
                            "small",
                            "blockquote",
                            "pre",
                            "code",
                            "h1",
                            "h2",
                            "h3",
                            "h4",
                            "h5",
                            "h6",
                            "ul",
                            "ol",
                            "li",
                            "table",
                            "thead",
                            "tbody",
                            "tfoot",
                            "tr",
                            "th",
                            "td",
                            "a",
                            "img")
                    .addAttributes("th", "colspan", "rowspan")
                    .addAttributes("td", "colspan", "rowspan")
                    .addAttributes("a", "href")
                    .addAttributes("img", "src", "alt")
                    .addProtocols("a", "href", "http", "https")
                    .addProtocols("img", "src", "http", "https");

    private ContestDescriptionSanitizer() {}

    static String sanitize(String html, String sourceUrl) {
        if (html == null || html.isEmpty()) {
            return html;
        }

        String baseUri = resolveHttpBaseUri(sourceUrl);
        Document dirty = Jsoup.parseBodyFragment(html, baseUri);
        dirty.select(DROP_TAGS_SELECTOR).remove();

        Document clean = new Cleaner(SAFELIST).clean(dirty);
        for (Element img : clean.select("img")) {
            if (img.attr("src").isBlank()) {
                img.remove();
            }
        }
        clean.outputSettings().prettyPrint(false);
        return clean.body().html().trim();
    }

    private static String resolveHttpBaseUri(String sourceUrl) {
        if (sourceUrl == null || sourceUrl.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(sourceUrl.trim());
            String scheme = uri.getScheme();
            if (scheme != null
                    && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))
                    && uri.getHost() != null) {
                return uri.toString();
            }
        } catch (IllegalArgumentException ignored) {
            return "";
        }
        return "";
    }
}
