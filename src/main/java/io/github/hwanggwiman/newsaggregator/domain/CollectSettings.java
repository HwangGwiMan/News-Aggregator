package io.github.hwanggwiman.newsaggregator.domain;

/**
 * 수집 결과의 뜻을 정하는 소스 설정: 어디서(url) 어떻게(HTML 선택자) 가져왔는지.
 *
 * <p>Dispatcher는 수집을 시작할 때의 값을 들고 있다가, 결과를 기록할 때 현재 값과 비교한다.
 * 그 사이 API로 바뀌었으면 결과는 옛 설정의 것이므로 기록하지 않는다(옛 ETag를 새 설정에 붙이지 않기 위해).
 *
 * @param htmlSelectors HTML 소스가 아니면 null
 */
public record CollectSettings(String url, HtmlSelectors htmlSelectors) {
}
