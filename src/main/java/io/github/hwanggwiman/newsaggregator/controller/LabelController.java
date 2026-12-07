package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.dto.LabelResponse;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 라벨 목록 (화면의 필터 칩, 라벨 입력 제안용). 라벨은 소스에 붙는 값이라 만들고 고치는 것은 소스 API로 한다.
 * 경로는 API 규칙(`/api/{복수형 자원}`)대로 따로 둔다.
 */
@RestController
@RequestMapping("/api/labels")
public class LabelController {

    private final SourceService sourceService;

    public LabelController(SourceService sourceService) {
        this.sourceService = sourceService;
    }

    @GetMapping
    public List<LabelResponse> list() {
        return sourceService.findLabels();
    }
}
