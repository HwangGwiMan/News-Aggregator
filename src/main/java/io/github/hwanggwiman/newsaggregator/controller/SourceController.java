package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.dto.FeedDiscoveryRequest;
import io.github.hwanggwiman.newsaggregator.dto.FeedDiscoveryResponse;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewRequest;
import io.github.hwanggwiman.newsaggregator.dto.HtmlPreviewResponse;
import io.github.hwanggwiman.newsaggregator.dto.OpmlImportResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceCreateRequest;
import io.github.hwanggwiman.newsaggregator.dto.SourceResponse;
import io.github.hwanggwiman.newsaggregator.dto.SourceUpdateRequest;
import io.github.hwanggwiman.newsaggregator.service.collector.FeedDiscoveryService;
import io.github.hwanggwiman.newsaggregator.service.collector.HtmlPreviewService;
import io.github.hwanggwiman.newsaggregator.service.source.OpmlService;
import io.github.hwanggwiman.newsaggregator.service.source.SourceService;
import jakarta.validation.Valid;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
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
    private final HtmlPreviewService htmlPreviewService;
    private final FeedDiscoveryService feedDiscoveryService;
    private final OpmlService opmlService;

    /** OPML 파일 형식. 표준 MIME 등록은 없지만 피드 리더들이 쓰는 이름. */
    static final MediaType TEXT_X_OPML = new MediaType("text", "x-opml", StandardCharsets.UTF_8);

    public SourceController(SourceService sourceService, HtmlPreviewService htmlPreviewService,
            FeedDiscoveryService feedDiscoveryService, OpmlService opmlService) {
        this.sourceService = sourceService;
        this.htmlPreviewService = htmlPreviewService;
        this.feedDiscoveryService = feedDiscoveryService;
        this.opmlService = opmlService;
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

    /**
     * HTML 선택자 미리보기: 소스를 만들지 않고 결과만 돌려주므로 201이 아니라 200.
     * 요청 안에서 상대 사이트를 기다린다(최대 연결 5초 + 읽기 10초, robots.txt 확인 포함 두 번까지).
     */
    @PostMapping("/html-preview")
    public HtmlPreviewResponse htmlPreview(@Valid @RequestBody HtmlPreviewRequest request) {
        return htmlPreviewService.preview(request);
    }

    /**
     * 사이트 주소로 RSS·Atom 피드 찾기: 미리보기처럼 만들지 않고 결과만 돌려주므로 200.
     * 요청 안에서 상대 사이트를 기다린다(robots.txt 확인 포함 두 번까지). 후보가 없어도 200 + 빈 목록.
     */
    @PostMapping("/feed-discovery")
    public FeedDiscoveryResponse feedDiscovery(@Valid @RequestBody FeedDiscoveryRequest request) {
        return feedDiscoveryService.discover(request);
    }

    /**
     * OPML 가져오기: 파일을 읽어 등록할 수 있는 피드 후보만 돌려준다(저장하지 않으므로 200).
     * 본문은 파일 바이트 그대로이고 Content-Type은 보지 않는다(text/x-opml, application/xml, octet-stream 모두).
     * 인코딩은 XML 선언을 보고 서버가 판단한다. 파일 하나뿐이라 multipart를 쓰지 않는다.
     */
    @PostMapping("/opml-import")
    public OpmlImportResponse opmlImport(InputStream body) throws IOException {
        return opmlService.readCandidates(body);
    }

    /** OPML 내보내기: RSS 소스(꺼진 소스 포함)를 파일로 내려받게 한다(attachment). */
    @GetMapping("/opml")
    public ResponseEntity<byte[]> opmlExport() {
        OpmlService.OpmlFile file = opmlService.export();
        return ResponseEntity.ok()
                .contentType(TEXT_X_OPML)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.filename()).build().toString())
                .body(file.content());
    }
}
