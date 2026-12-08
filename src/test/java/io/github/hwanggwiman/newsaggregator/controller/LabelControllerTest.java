package io.github.hwanggwiman.newsaggregator.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import io.github.hwanggwiman.newsaggregator.config.ClockConfig;
import io.github.hwanggwiman.newsaggregator.config.SecurityConfig;
import io.github.hwanggwiman.newsaggregator.dto.LabelResponse;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import io.github.hwanggwiman.newsaggregator.support.LoggedInMockMvc;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/** HTTP 계층만: 응답 JSON 모양. 개수 세기와 정렬은 SourceLabelIntegrationTest가 본다. */
@WebMvcTest(LabelController.class)
@Import({SecurityConfig.class, ClockConfig.class, LoggedInMockMvc.class})
class LabelControllerTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    SourceService sourceService;

    @Test
    void returnsLabelsWithSourceCount() {
        given(sourceService.findLabels()).willReturn(List.of(new LabelResponse("경제", 2), new LabelResponse("공공", 1)));

        MvcTestResult result = mvc.get().uri("/api/labels").exchange();

        assertThat(result).hasStatusOk().hasContentTypeCompatibleWith(MediaType.APPLICATION_JSON);
        assertThat(result).bodyJson().extractingPath("$[*].name").asArray().containsExactly("경제", "공공");
        assertThat(result).bodyJson().extractingPath("$[*].sourceCount").asArray().containsExactly(2, 1);
    }

    @Test
    void noLabelsIsEmptyArray() {
        given(sourceService.findLabels()).willReturn(List.of());

        assertThat(mvc.get().uri("/api/labels").exchange()).bodyJson().extractingPath("$").asArray().isEmpty();
    }
}
