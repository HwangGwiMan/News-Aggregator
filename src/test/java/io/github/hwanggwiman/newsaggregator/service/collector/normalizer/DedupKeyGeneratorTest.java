package io.github.hwanggwiman.newsaggregator.service.collector.normalizer;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class DedupKeyGeneratorTest {

    private final DedupKeyGenerator generator = new DedupKeyGenerator();
    private final UrlNormalizer normalizer = new UrlNormalizer();

    @Test
    void producesSha256Hex() {
        // "abc"의 SHA-256은 표준 문서(FIPS 180-2)에 나오는 값이다.
        assertThat(generator.generate("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    }

    @Test
    void isAlways64LowercaseHexChars() {
        String longUrl = "https://example.com/" + "a".repeat(5000);

        assertThat(generator.generate(longUrl)).matches("[0-9a-f]{64}");
        assertThat(generator.generate("https://example.com/")).matches("[0-9a-f]{64}");
    }

    @Test
    void sameInputGivesSameKey() {
        assertThat(generator.generate("https://example.com/a"))
                .isEqualTo(generator.generate("https://example.com/a"));
    }

    /** 정규화와 함께 쓰면, 표기만 다른 같은 기사는 같은 키가 된다. */
    @ParameterizedTest
    @ValueSource(strings = {
            "http://www.Example.com/news/1/?utm_source=rss&id=7#top",
            "https://example.com:443/news/1?id=7",
            "https://EXAMPLE.com/news/./1?fbclid=abc&id=7",
    })
    void differentNotationsOfSameArticleGiveSameKey(String url) {
        String expected = generator.generate("https://example.com/news/1?id=7");

        assertThat(generator.generate(normalizer.normalize(url))).isEqualTo(expected);
    }

    @Test
    void differentArticlesGiveDifferentKeys() {
        String first = generator.generate(normalizer.normalize("https://example.com/news/1"));
        String second = generator.generate(normalizer.normalize("https://example.com/news/2"));

        assertThat(first).isNotEqualTo(second);
    }
}
