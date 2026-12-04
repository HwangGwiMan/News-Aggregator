package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * 소스 관리 API. 컨트롤러는 HTTP 변환(상태 코드, 헤더, 검증 트리거)만 하고 규칙은 SourceService가 맡는다.
 * 오류는 controller.ApiExceptionHandler가 ProblemDetail로 바꾼다.
 */
@RestController
@RequestMapping("/api/sources")
public class SourceController {

    private final SourceService sourceService;

    public SourceController(SourceService sourceService) {
        this.sourceService = sourceService;
    }

    /** 201 Created + Location 헤더(새 소스의 주소): REST에서 "새로 만들었다"를 알리는 표준 방식. */
    @PostMapping
    public ResponseEntity<SourceResponse> create(@Valid @RequestBody SourceCreateRequest request) {
        SourceResponse created = sourceService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    public List<SourceResponse> list() {
        return sourceService.findAll();
    }

    @GetMapping("/{id}")
    public SourceResponse get(@PathVariable Long id) {
        return sourceService.find(id);
    }

    @PatchMapping("/{id}")
    public SourceResponse update(@PathVariable Long id, @Valid @RequestBody SourceUpdateRequest request) {
        return sourceService.update(id, request);
    }

    /** 202 Accepted: 요청은 받았고 실제 수집은 나중에(Dispatcher 다음 실행) 일어난다는 뜻. */
    @PostMapping("/{id}/fetch-now")
    public ResponseEntity<SourceResponse> fetchNow(@PathVariable Long id) {
        return ResponseEntity.accepted().body(sourceService.fetchNow(id));
    }
}
