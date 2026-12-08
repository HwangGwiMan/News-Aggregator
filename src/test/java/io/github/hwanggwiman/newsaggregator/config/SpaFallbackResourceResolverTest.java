package io.github.hwanggwiman.newsaggregator.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.hwanggwiman.newsaggregator.config.SpaResourceConfig.SpaFallbackResourceResolver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpaFallbackResourceResolverTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "sources", "sources/new", "sources/12/edit", "apis", "api-docs", "my.dir/screen"})
    void screenAddresses(String path) {
        assertThat(SpaFallbackResourceResolver.isClientRoute(path)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"api", "api/", "api/items", "API/items", "actuator", "actuator/health",
            "favicon.ico", "assets/app.js", "sources/logo.png", "robots.txt"})
    void notScreenAddresses(String path) {
        assertThat(SpaFallbackResourceResolver.isClientRoute(path)).isFalse();
    }
}
