package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/** Spring 없이 실행하는 순수 단위 테스트. 규칙을 추가하면 표에 한 줄을 더한다. */
class UrlNormalizerTest {

    private final UrlNormalizer normalizer = new UrlNormalizer();

    @ParameterizedTest(name = "[{index}] {2}: {0}")
    @CsvSource(delimiterString = " | ", textBlock = """
            # 입력                                                    | 기대 결과                                        | 규칙
            '  https://example.com/a  '                               | https://example.com/a                            | 앞뒤 공백 제거
            HTTPS://News.Example.COM/a                                | https://news.example.com/a                       | scheme, host 소문자
            https://example.com/News/A                                | https://example.com/News/A                       | 경로 대소문자는 유지
            http://example.com/a                                      | https://example.com/a                            | http를 https로
            https://www.example.com/a                                 | https://example.com/a                            | www. 제거
            https://m.example.com/a                                   | https://m.example.com/a                          | m.은 유지
            https://example.com:443/a                                 | https://example.com/a                            | https 기본 포트 제거
            http://example.com:80/a                                   | https://example.com/a                            | http 기본 포트 제거
            https://example.com:8080/a                                | https://example.com:8080/a                       | 기본 포트가 아니면 유지
            https://example.com/a#comments                            | https://example.com/a                            | fragment 제거
            https://example.com/a?id=1&utm_source=rss&utm_medium=feed | https://example.com/a?id=1                       | utm_* 제거
            https://example.com/a?UTM_Source=rss&id=1                 | https://example.com/a?id=1                       | 추적 파라미터는 대소문자 무시
            https://example.com/a?fbclid=x&gclid=y&_ga=z              | https://example.com/a                            | 추적 파라미터만 있으면 쿼리 제거
            https://example.com/a?ref=main                            | https://example.com/a?ref=main                   | ref는 유지
            https://example.com/a?b=2&a=1                             | https://example.com/a?a=1&b=2                    | 쿼리 이름순 정렬
            https://example.com/a?tag=z&b=1&tag=a                     | https://example.com/a?b=1&tag=z&tag=a            | 같은 이름끼리는 순서 유지
            https://example.com/a?                                    | https://example.com/a                            | 빈 쿼리 제거
            https://example.com/a?&&id=1&                             | https://example.com/a?id=1                       | 빈 파라미터 제거
            https://example.com/news/1/                               | https://example.com/news/1                       | 끝의 / 제거
            https://example.com/news/1//                              | https://example.com/news/1                       | 끝의 / 여러 개 제거
            https://example.com/                                      | https://example.com/                             | 루트 /는 유지
            https://example.com                                       | https://example.com/                             | 경로가 없으면 /
            https://example.com/a/./b/../c                            | https://example.com/a/c                          | ., .. 경로 정리
            https://example.com/뉴스                                   | https://example.com/%EB%89%B4%EC%8A%A4           | 한글 경로 인코딩
            https://example.com/%eb%89%b4%ec%8a%a4                    | https://example.com/%EB%89%B4%EC%8A%A4           | 16진수 대문자로
            https://example.com/search?q=정치                          | https://example.com/search?q=%EC%A0%95%EC%B9%98  | 한글 쿼리 인코딩
            https://example.com/%7Euser/%41                           | https://example.com/~user/A                      | 인코딩 불필요한 문자는 디코딩
            https://example.com/a%2Fb                                 | https://example.com/a%2Fb                        | 의미 있는 인코딩(/)은 유지
            https://example.com/search?q=a b                          | https://example.com/search?q=a%20b               | 공백 인코딩
            https://한글.kr/a                                          | https://xn--bj0bj06e.kr/a                        | 한글 도메인을 punycode로
            """)
    void normalizes(String input, String expected, String rule) {
        assertThat(normalizer.normalize(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
            "   ",
            "not a url",
            "/relative/path",
            "example.com/a",
            "ftp://example.com/a",
            "mailto:reporter@example.com",
            "javascript:alert(1)",
            "https://",
            "https://example.com/%zz",
    })
    void rejectsInvalidUrl(String input) {
        assertThatThrownBy(() -> normalizer.normalize(input))
                .isInstanceOf(InvalidUrlException.class);
    }
}
