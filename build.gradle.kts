plugins {
    java
    id("org.springframework.boot") version "4.2.0"
    id("io.spring.dependency-management") version "1.1.7"
}

group = "io.github.hwanggwiman"
version = "0.0.1-SNAPSHOT"

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(21)
    }
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    implementation("org.springframework.boot:spring-boot-starter-data-jpa")
    implementation("org.springframework.boot:spring-boot-starter-flyway")
    implementation("org.flywaydb:flyway-database-postgresql")
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    // 요청 본문 검증(@Valid, @NotBlank 등). Bean Validation 구현체(Hibernate Validator) 포함
    implementation("org.springframework.boot:spring-boot-starter-validation")
    // 운영 상태 확인(/actuator/health). 노출은 health만 (application.yml)
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.jsoup:jsoup:1.24.1")
    implementation("com.rometools:rome:2.1.0")
    // robots.txt 해석 (RFC 9309). Apache Nutch, StormCrawler 등 크롤러가 쓰는 라이브러리
    implementation("com.github.crawler-commons:crawler-commons:1.6")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    // @WebMvcTest: Boot 4부터 웹 슬라이스 테스트가 별도 모듈로 분리됨
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
    useJUnitPlatform()
    // 테스트 중에 자동 수집이 백그라운드에서 돌면 테스트 데이터를 건드리므로 끈다.
    // 시스템 속성은 application.yml보다 우선한다.
    systemProperty("collector.scheduler.enabled", "false")
    // 테스트용 HTTP 서버(support/TestHttpServer)가 127.0.0.1에서 돌기 때문에 내부 주소 요청을 허용한다.
    // 주소 제한을 확인하는 테스트는 @SpringBootTest(properties)로 다시 끈다.
    systemProperty("collector.http.allow-private-addresses", "true")
}
