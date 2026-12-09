package io.github.hwanggwiman.newsaggregator.service;

/** 없는 기사를 가리켰을 때. API에서는 404가 된다(controller.ApiExceptionHandler). */
public class ItemNotFoundException extends RuntimeException {

    public ItemNotFoundException(Long id) {
        super("기사를 찾을 수 없음: id=" + id);
    }
}
