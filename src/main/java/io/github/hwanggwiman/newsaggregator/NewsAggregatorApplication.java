package io.github.hwanggwiman.newsaggregator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** @ConfigurationPropertiesScan: @ConfigurationProperties가 붙은 설정 record를 찾아 자동으로 빈으로 등록한다. */
@SpringBootApplication
@ConfigurationPropertiesScan
public class NewsAggregatorApplication {

    public static void main(String[] args) {
        SpringApplication.run(NewsAggregatorApplication.class, args);
    }
}
