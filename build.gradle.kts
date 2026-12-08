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
    // API 인증: 혼자 쓰는 세션 로그인 (config/SecurityConfig)
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.jsoup:jsoup:1.24.1")
    implementation("com.rometools:rome:2.1.0")
    // robots.txt 해석 (RFC 9309). Apache Nutch, StormCrawler 등 크롤러가 쓰는 라이브러리
    implementation("com.github.crawler-commons:crawler-commons:1.6")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
    // @WebMvcTest: Boot 4부터 웹 슬라이스 테스트가 별도 모듈로 분리됨
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    // @WithMockUser, csrf() 등 보안 테스트 도구
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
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
    // 로그인 계정은 기본값이 없어 테스트에서도 넣어야 앱이 시작한다. 비밀번호 "test-password"의 bcrypt 해시
    // (테스트가 빠르게 비용 4. 운영 해시는 caddy hash-password의 기본 14). Kotlin 문자열이라 $를 \$로 씀
    systemProperty("auth.username", "tester")
    systemProperty("auth.password-hash", "\$2a\$04\$bPQlCfcVM/ZD97WW/m82nel61DjjGIeB.jsWQACYv7QPdWv37UGue")
}

// 로컬 개발용 로그인 계정: 아이디 dev, 비밀번호 dev-password. 계정에는 기본값이 없어(config.AuthProperties) 이것이 없으면
// bootRun이 시작하지 않는다. 운영(Docker 이미지)은 bootRun이 아니라 java -jar로 돌기 때문에 이 계정이 딸려 가지 않는다.
// 환경변수 AUTH_USERNAME/AUTH_PASSWORDHASH가 있으면 그것을 쓴다 (시스템 속성이 환경변수보다 우선하므로 없을 때만 넣음)
tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    if (System.getenv("AUTH_USERNAME") == null) {
        systemProperty("auth.username", "dev")
    }
    if (System.getenv("AUTH_PASSWORDHASH") == null) {
        systemProperty("auth.password-hash", "\$2a\$10\$8nEYzbZojbzr.zKacDkdm.wKS1Ax/LWfL85/FuG3yx00ha.f9rbNa")
    }
}
