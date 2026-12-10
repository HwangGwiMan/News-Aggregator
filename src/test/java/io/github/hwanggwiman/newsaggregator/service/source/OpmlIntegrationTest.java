package io.github.hwanggwiman.newsaggregator.service.source;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.domain.SourceType;
import io.github.hwanggwiman.newsaggregator.dto.HtmlSelectorsDto;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * 처음부터 끝까지: 실제 빈 구성과 DB로 OPML 가져오기(등록 여부 조회, 크기 제한)와 내보내기(RSS만, 라벨 폴더),
 * 그리고 내보낸 파일을 다시 가져오면 같은 소스로 알아보는지 확인한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, LoggedInMockMvc.class})
class OpmlIntegrationTest {

    @Autowired
    MockMvcTester mvc;

    @Autowired
    SourceService sourceService;

    @Autowired
    SourceRepository sourceRepository;

    @AfterEach
    void tearDown() {
        sourceRepository.deleteAllInBatch();
    }

    private MvcTestResult importFile(byte[] content) {
        return mvc.post().uri("/api/sources/opml-import").contentType("text/x-opml").content(content).exchange();
    }

    private SourceResponse rss(String name, String url, List<String> labels) {
        return sourceService.create(new SourceCreateRequest(name, SourceType.RSS, url, null, null, labels));
    }

    @Test
    void importMarksFeedsAlreadyRegisteredWithSameUrl() {
        // 한글 도메인은 등록과 가져오기 모두 punycode로 바꾸므로 같은 소스로 알아본다
        SourceResponse registered = rss("한글 도메인", "https://한글.kr/rss", List.of());
        byte[] file = """
                <?xml version="1.0" encoding="UTF-8"?>
                <opml version="2.0"><body>
                  <outline text="뉴스"><outline text="등록됨" xmlUrl="https://한글.kr/rss"/></outline>
                  <outline text="새 피드" xmlUrl="https://new.example.com/rss"/>
                </body></opml>
                """.getBytes(StandardCharsets.UTF_8);

        MvcTestResult result = importFile(file);

        assertThat(result).hasStatus(HttpStatus.OK);
        assertThat(result).bodyJson().isStrictlyEqualTo("""
                {"feeds": [
                  {"url": "https://xn--bj0bj06e.kr/rss", "name": "등록됨", "labels": ["뉴스"],
                   "registeredSourceId": %d},
                  {"url": "https://new.example.com/rss", "name": "새 피드", "labels": [], "registeredSourceId": null}],
                 "skipped": []}
                """.formatted(registered.id()));
    }

    @Test
    void exportContainsRssSourcesIncludingDisabledAndReimportFindsThemAll() {
        SourceResponse economy = rss("경제 뉴스", "https://a.example.com/rss", List.of("경제", "공공"));
        SourceResponse disabled = rss("꺼진 & 소스", "https://b.example.com/rss?x=1&y=2", List.of());
        sourceService.update(disabled.id(), new SourceUpdateRequest(null, null, null, false, null, null));
        sourceService.create(new SourceCreateRequest("HTML 소스", SourceType.HTML, "https://c.example.com/list",
                null, new HtmlSelectorsDto("li", null, null, null, null, null), List.of("경제")));

        MvcTestResult exported = mvc.get().uri("/api/sources/opml").exchange();

        assertThat(exported).hasStatus(HttpStatus.OK)
                .hasContentTypeCompatibleWith(MediaType.parseMediaType("text/x-opml"));
        assertThat(exported.getResponse().getHeader("Content-Disposition"))
                .matches("attachment; filename=\"news-aggregator-\\d{8}\\.opml\"");
        byte[] file = exported.getResponse().getContentAsByteArray();
        // HTML 소스는 OPML로 나타낼 수 없어 빠진다
        assertThat(new String(file, StandardCharsets.UTF_8)).doesNotContain("c.example.com");

        MvcTestResult reimported = importFile(file);

        assertThat(reimported).hasStatus(HttpStatus.OK);
        assertThat(reimported).bodyJson().isStrictlyEqualTo("""
                {"feeds": [
                  {"url": "https://a.example.com/rss", "name": "경제 뉴스", "labels": ["경제", "공공"],
                   "registeredSourceId": %d},
                  {"url": "https://b.example.com/rss?x=1&y=2", "name": "꺼진 & 소스", "labels": [],
                   "registeredSourceId": %d}],
                 "skipped": []}
                """.formatted(economy.id(), disabled.id()));
    }

    @Test
    void fileOverLimitIs413ProblemDetail() {
        byte[] file = new byte[OpmlService.MAX_BYTES + 1];
        Arrays.fill(file, (byte) ' ');

        MvcTestResult result = importFile(file);

        assertThat(result).hasStatus(HttpStatus.CONTENT_TOO_LARGE)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }

    @Test
    void fileAtLimitIsRead() {
        byte[] head = "<opml><body></body></opml>".getBytes(StandardCharsets.UTF_8);
        byte[] file = new byte[OpmlService.MAX_BYTES];
        Arrays.fill(file, (byte) ' ');
        System.arraycopy(head, 0, file, 0, head.length);

        assertThat(importFile(file)).hasStatus(HttpStatus.OK);
    }

    @Test
    void notOpmlIs422ProblemDetail() {
        MvcTestResult result = importFile("<html><body>사이트</body></html>".getBytes(StandardCharsets.UTF_8));

        assertThat(result).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
    }
}
