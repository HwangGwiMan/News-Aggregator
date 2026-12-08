package io.github.hwanggwiman.newsaggregator.config;

import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * 화면(Vue 빌드 결과)을 같은 jar에서 내보낸다. 배포 이미지는 {@code frontend/dist}를 {@code classpath:/static/}에 넣는다.
 *
 * <ul>
 *   <li>{@code /assets/**}: 파일 이름에 내용 해시가 붙어 있어(Vite) 내용이 바뀌면 이름도 바뀐다. 그래서 1년 동안 다시 묻지 않게 한다.
 *   <li>그 밖의 파일({@code index.html}, {@code favicon.ico}): 매번 바뀌었는지 묻게 한다({@code no-cache}). 배포 직후
 *       옛 {@code index.html}이 옛 해시의 파일을 가리켜 화면이 깨지는 일을 막는다.
 *   <li>화면 주소({@code /sources/new} 등): 그런 파일은 없으므로 {@code index.html}을 준다(SPA fallback). 화면이
 *       {@code createWebHistory}라 새로 고치거나 주소로 바로 들어오면 서버가 이 경로를 받는다.
 * </ul>
 *
 * <p>Spring Boot의 기본 정적 리소스 처리({@code /**})는 같은 패턴을 여기서 등록하면 물러난다.
 * 컨트롤러가 먼저 고르고, 어느 컨트롤러에도 맞지 않는 요청만 여기로 온다.
 */
@Configuration(proxyBeanMethods = false)
public class SpaResourceConfig implements WebMvcConfigurer {

    static final String STATIC_LOCATION = "classpath:/static/";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 없는 /assets/x.js에 index.html을 주면 브라우저는 HTML을 스크립트로 읽어 알아보기 힘든 오류를 낸다 → fallback 없음
        registry.addResourceHandler("/assets/**")
                .addResourceLocations(STATIC_LOCATION + "assets/")
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());
        registry.addResourceHandler("/**")
                .addResourceLocations(STATIC_LOCATION)
                .setCacheControl(CacheControl.noCache())
                // 찾은 결과를 캐시하지 않는다(false): 캐시는 요청 경로마다 쌓이고 크기 제한이 없어서, 아무 화면 주소나
                // 계속 보내면 메모리가 늘어난다. 파일 하나 찾는 비용은 작다
                .resourceChain(false)
                .addResolver(new SpaFallbackResourceResolver());
    }

    /** 파일이 없고 화면 주소로 보이는 경로면 {@code index.html}을 준다. */
    static class SpaFallbackResourceResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            Resource file = super.getResource(resourcePath, location);
            if (file != null || !isClientRoute(resourcePath)) {
                return file;
            }
            return super.getResource("index.html", location);
        }

        /**
         * 화면이 처리할 주소인지. 경로는 앞의 {@code /}가 없는 모양({@code sources/new})이다.
         *
         * <ul>
         *   <li>{@code api/}, {@code actuator/} 아래는 아니다: 없는 API에 HTML을 주면 화면이 JSON 대신 HTML을 받는다.
         *       지금처럼 404 ProblemDetail이 나가야 한다
         *   <li>마지막 부분에 점이 있으면 파일 요청이다({@code robots.txt}, {@code app.js}): 없으면 404
         * </ul>
         */
        static boolean isClientRoute(String path) {
            String first = path.contains("/") ? path.substring(0, path.indexOf('/')) : path;
            String lowerFirst = first.toLowerCase(Locale.ROOT);
            if (lowerFirst.equals("api") || lowerFirst.equals("actuator")) {
                return false;
            }
            String last = path.substring(path.lastIndexOf('/') + 1);
            return !last.contains(".");
        }
    }
}
