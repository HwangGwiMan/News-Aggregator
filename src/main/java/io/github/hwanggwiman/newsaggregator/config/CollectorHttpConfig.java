package io.github.hwanggwiman.newsaggregator.config;

import java.net.http.HttpClient;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** 수집기 전용 RestClient. 다른 용도의 HTTP 호출과 설정(타임아웃, User-Agent)을 섞지 않으려고 따로 만든다. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CollectorHttpProperties.class)
public class CollectorHttpConfig {

    @Bean
    public RestClient collectorRestClient(RestClient.Builder builder, CollectorHttpProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                // 피드 주소가 http → https 등으로 옮겨진 경우를 따라간다. (https → http로 낮추는 이동은 따라가지 않음)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        return builder
                .requestFactory(requestFactory)
                .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
                .build();
    }
}
