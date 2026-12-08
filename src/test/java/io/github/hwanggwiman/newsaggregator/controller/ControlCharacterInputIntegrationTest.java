package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.TestcontainersConfiguration;
import io.github.hwanggwiman.newsaggregator.repository.SourceRepository;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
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
 * #56: 입력의 NUL(U+0000)이 검증을 지나 PostgreSQL까지 가면 처리되지 않은 예외(500)가 됐다.
 * 원인이 DB 단계라 웹 계층만 띄우는 테스트로는 재현되지 않으므로, 실제 DB까지 가는 경로로 400인지 확인한다.
 * (MockMvcTester는 처리되지 않은 예외를 그대로 던지므로, 고치기 전에는 이 테스트가 예외로 실패한다)
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, LoggedInMockMvc.class})
class ControlCharacterInputIntegrationTest {

    /** JSON 문자열 안의 NUL 이스케이프. */
    private static final String NUL = "\\u0000";

    @Autowired
    MockMvcTester mvc;

    @Autowired
    SourceRepository sourceRepository;

    private MvcTestResult createSource(String json) {
        return mvc.post().uri("/api/sources").contentType(MediaType.APPLICATION_JSON).content(json).exchange();
    }

    private static void assertBadRequestOn(MvcTestResult result, String field) {
        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().containsExactly(field);
    }

    @Test
    void sourceNameWithNul() {
        long before = sourceRepository.count();

        assertBadRequestOn(createSource("""
                {"name": "a%sb", "type": "RSS", "url": "https://nul-name.example.com/rss"}
                """.formatted(NUL)), "name");
        assertThat(sourceRepository.count()).isEqualTo(before);
    }

    @Test
    void searchQueryWithNul() {
        assertBadRequestOn(mvc.get().uri("/api/items").param("q", "a\u0000b").exchange(), "q");
    }

    @Test
    void selectorAttributeValueWithNul() {
        long before = sourceRepository.count();

        assertBadRequestOn(createSource("""
                {"name": "예제", "type": "HTML", "url": "https://nul-selector.example.com/",
                 "html": {"itemSelector": "li", "titleSelector": "a[title=x%s]"}}
                """.formatted(NUL)), "html.titleSelector");
        assertThat(sourceRepository.count()).isEqualTo(before);
    }
}
