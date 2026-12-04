package io.github.hwanggwiman.newsaggregator.service.source;

import io.github.hwanggwiman.newsaggregator.domain.SourceType;

/** HTML 소스가 아닌데 선택자 설정을 바꾸려 할 때. (유형은 바꿀 수 없으므로 요청만 보고는 알 수 없어 서비스가 판단한다) */
public class HtmlSelectorsNotAllowedException extends RuntimeException {

    public HtmlSelectorsNotAllowedException(SourceType type) {
        super("html(선택자 설정)은 HTML 소스에만 쓸 수 있습니다 (이 소스: " + type + ")");
    }
}
