package io.github.hwanggwiman.newsaggregator.config;

import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.GuardedRedirectInterceptor;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.OutboundAddressPolicy;
import io.github.hwanggwiman.newsaggregator.service.collector.fetcher.PublicAddressPolicy;
import java.net.http.HttpClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** 수집기 전용 RestClient. 다른 용도의 HTTP 호출과 설정(타임아웃, User-Agent, 주소 제한)을 섞지 않으려고 따로 만든다. */
@Configuration(proxyBeanMethods = false)
public class CollectorHttpConfig {

    /** 수집기가 요청할 수 있는 주소. 기본은 공개 인터넷 주소만 (collector.http.allow-private-addresses=false). */
    @Bean
    public OutboundAddressPolicy collectorAddressPolicy(CollectorHttpProperties properties) {
        return new PublicAddressPolicy(properties.allowPrivateAddresses());
    }

    @Bean
    public RestClient collectorRestClient(RestClient.Builder builder, CollectorHttpProperties properties,
            OutboundAddressPolicy collectorAddressPolicy) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                // 리다이렉트는 인터셉터가 한 단계씩 주소를 검사하며 따라간다. HttpClient가 따라가면 검사를 건너뛴다.
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        return builder
                .requestFactory(requestFactory)
                .requestInterceptor(new GuardedRedirectInterceptor(collectorAddressPolicy))
                .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
                .build();
    }
}
