package io.github.hwanggwiman.newsaggregator.service.collector.fetcher;

/**
 * 리다이렉트를 따라가기 전에 다음 주소로 가도 되는지 묻는다. 거부하려면 예외를 던진다.
 *
 * <p>HTML 소스는 {@code robotsPolicy::checkRedirect}를 넘겨, 옮겨 간 주소의 robots.txt 규칙도 페이지를 요청하기 <b>전에</b> 확인한다.
 * 확인 내용을 빈으로 주입하지 않고 요청마다 넘기는 이유: robots.txt 확인(HttpRobotsPolicy)이 수집용 RestClient를 쓰는데,
 * 그 RestClient를 만들 때 리다이렉트 인터셉터가 필요하다. 인터셉터가 RobotsPolicy 빈을 받으면 둘이 서로를 기다린다.
 * 요청마다 넘기면 인터셉터는 robots.txt를 몰라도 되고, robots.txt 요청 자신은 확인 없이(NONE) 보내므로 무한 확인도 없다.
 *
 * <p>첫 주소는 확인하지 않는다. 첫 주소는 부르는 쪽(SourceCollector, HtmlPreviewService)이 Fetcher 전에 확인한다.
 */
@FunctionalInterface
public interface RedirectCheck {

    /** 확인하지 않는다 (RSS, robots.txt 요청). */
    RedirectCheck NONE = nextUrl -> {
    };

    /**
     * @param nextUrl 리다이렉트로 다음에 요청할 주소 (주소 검사는 이미 통과)
     * @throws RuntimeException 가면 안 될 때. RestClient가 감싸지 않으므로 Fetcher를 부른 쪽까지 그대로 올라간다
     */
    void check(String nextUrl);
}
