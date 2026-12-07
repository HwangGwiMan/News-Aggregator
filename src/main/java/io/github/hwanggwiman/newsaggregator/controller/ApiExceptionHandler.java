package io.github.hwanggwiman.newsaggregator.controller;

import io.github.hwanggwiman.newsaggregator.service.collector.adapter.AdapterException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.FetchException;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.RobotsDisallowedException;
import io.github.hwanggwiman.newsaggregator.service.source.DuplicateSourceUrlException;
import io.github.hwanggwiman.newsaggregator.service.source.HtmlSelectorsNotAllowedException;
import io.github.hwanggwiman.newsaggregator.service.source.SourceNotFoundException;
import io.github.hwanggwiman.newsaggregator.service.source.UnsupportedSourceTypeException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * API 오류를 모두 ProblemDetail(RFC 9457, Content-Type: application/problem+json)로 응답한다.
 * <pre>
 * { "type": "about:blank", "title": "Not Found", "status": 404, "detail": "소스를 찾을 수 없음: id=1", "instance": "/api/sources/1" }
 * </pre>
 *
 * <p>ResponseEntityExceptionHandler를 상속하면 스프링 MVC 자체 오류(잘못된 JSON, 없는 enum 값, 지원하지 않는 메서드 등)도
 * 같은 형식으로 나간다. 서비스의 예외는 HTTP를 모르게 두고, 상태 코드는 여기서만 정한다.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    /** 검증 실패 한 건: 어느 필드가 왜 틀렸는지. */
    public record FieldViolation(String field, String message) {
    }

    @ExceptionHandler(SourceNotFoundException.class)
    public ProblemDetail handleNotFound(SourceNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(DuplicateSourceUrlException.class)
    public ProblemDetail handleDuplicateUrl(DuplicateSourceUrlException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    /** 요청 검증으로는 알 수 없는(현재 소스 유형을 봐야 하는) 필드 오류. 검증 실패와 같은 errors 형식으로 알려 준다. */
    @ExceptionHandler(HtmlSelectorsNotAllowedException.class)
    public ProblemDetail handleHtmlSelectorsNotAllowed(HtmlSelectorsNotAllowedException e) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다");
        body.setProperty("errors", List.of(new FieldViolation("html", e.getMessage())));
        return body;
    }

    @ExceptionHandler(UnsupportedSourceTypeException.class)
    public ProblemDetail handleUnsupportedType(UnsupportedSourceTypeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    /*
     * 수집 단계의 실패(소스 실패와 같은 예외). Dispatcher는 이 예외를 안에서 잡아 last_error에 남기므로,
     * 컨트롤러까지 올라오는 것은 요청 안에서 수집 단계를 실행하는 미리보기(HtmlPreviewService)뿐이다.
     *
     * 422: 요청 형식은 맞지만 이 설정으로는 수집할 수 없음 → 사용자가 URL이나 선택자를 고쳐야 한다
     * 502: 상대 사이트에서 받지 못함 → 설정 문제가 아닐 수 있고, 나중에 다시 해 볼 수 있다
     */

    /** 선택자에 맞는 요소가 없음, HTML을 읽을 수 없음. */
    @ExceptionHandler(AdapterException.class)
    public ProblemDetail handleAdapterFailure(AdapterException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }

    /**
     * robots.txt 때문에 수집하지 않음. 수집기에게는 이유와 상관없이 "전부 금지"지만, 사용자가 할 일은 이유마다 다르다.
     * <ul>
     *   <li>규칙이 금지 → 422 (다른 페이지를 골라야 함)</li>
     *   <li>robots.txt 요청이 내부 주소라 막힘 → 422 (URL을 고쳐야 함. FetchException의 내부 주소와 같은 판단)</li>
     *   <li>robots.txt를 가져올 수 없음(429·5xx·연결 실패·타임아웃) → 502 (상대 서버 문제, 나중에 다시)</li>
     * </ul>
     */
    @ExceptionHandler(RobotsDisallowedException.class)
    public ProblemDetail handleRobotsDisallowed(RobotsDisallowedException e) {
        HttpStatus status = e.isUnavailable() && !e.isBlockedAddress()
                ? HttpStatus.BAD_GATEWAY : HttpStatus.UNPROCESSABLE_CONTENT;
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }

    /**
     * 내부 주소라 막힌 경우는 상대 사이트가 실패한 것이 아니라 우리가 거부한 것이므로 422(URL을 고쳐야 함).
     * 그 밖의 실패(연결 실패, 타임아웃, 2xx가 아닌 응답, 크기 초과)는 502.
     */
    @ExceptionHandler(FetchException.class)
    public ProblemDetail handleFetchFailure(FetchException e) {
        HttpStatus status = e.isBlockedAddress() ? HttpStatus.UNPROCESSABLE_CONTENT : HttpStatus.BAD_GATEWAY;
        return ProblemDetail.forStatusAndDetail(status, e.getMessage());
    }

    /** @Valid 검증 실패: 틀린 필드를 모두 errors에 담아 한 번에 알려 준다. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = ex.getBody();
        body.setDetail("입력값이 올바르지 않습니다");
        List<FieldViolation> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(ApiExceptionHandler::toViolation)
                .toList();
        body.setProperty("errors", errors);
        return handleExceptionInternal(ex, body, headers, status, request);
    }

    /**
     * 바인딩 실패(예: 숫자 자리에 "abc")는 스프링의 기본 메시지에 내부 클래스 이름이 섞여 있어(Failed to convert ...
     * java.lang.Integer) 그대로 내보내지 않는다. 검증 실패는 제약에 적힌 메시지를 그대로 쓴다.
     */
    private static FieldViolation toViolation(FieldError error) {
        String message = error.isBindingFailure() ? "형식이 올바르지 않습니다" : error.getDefaultMessage();
        return new FieldViolation(error.getField(), message);
    }

    /**
     * JSON 문법 오류, 없는 enum 값(예: "type": "PODCAST") 등 본문을 객체로 바꾸지 못한 경우.
     * 파서의 원래 메시지에는 내부 클래스 이름이 섞여 있어 그대로 내보내지 않는다.
     */
    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(status,
                "요청 본문을 읽을 수 없습니다. JSON 형식과 값(예: type은 RSS, HTML, API 중 하나)을 확인하세요");
        return handleExceptionInternal(ex, body, headers, status, request);
    }
}
