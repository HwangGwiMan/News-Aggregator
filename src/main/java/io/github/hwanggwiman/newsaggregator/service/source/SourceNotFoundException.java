package io.github.hwanggwiman.newsaggregator.service.source;

/** 없는 소스를 찾았을 때. API에서는 404가 된다(controller.ApiExceptionHandler). */
public class SourceNotFoundException extends RuntimeException {

    public SourceNotFoundException(Long id) {
        super("소스를 찾을 수 없음: id=" + id);
    }
}
