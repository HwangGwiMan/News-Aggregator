# syntax=docker/dockerfile:1
# 운영 이미지: 화면(Vue)과 API(Spring)를 jar 하나에 넣는다. 결정과 이유는 CLAUDE.md "배포".
# 빌드: docker build -t news-aggregator .   (보통은 deploy/compose.yaml이 빌드한다)
#
# 테스트는 여기서 돌리지 않는다: 테스트는 Testcontainers로 Docker가 필요하고, CI와 로컬 ./gradlew build가 이미 돌린다.

# 1) 화면 빌드. CI의 frontend job과 같은 LTS를 쓴다 (frontend/CLAUDE.md의 LTS 권장)
FROM node:lts-alpine AS frontend
WORKDIR /app/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci
COPY frontend/ ./
# 타입 검사(vue-tsc) + vite build → dist/
RUN npm run build

# 2) jar 빌드. 화면 빌드 결과를 static/에 넣으면 Spring이 내보낸다 (config/SpaResourceConfig)
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /app
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
COPY src/main src/main
COPY --from=frontend /app/frontend/dist src/main/resources/static
RUN --mount=type=cache,target=/root/.gradle ./gradlew --no-daemon bootJar \
    && cp build/libs/*.jar app.jar

# 3) 실행. JDK 대신 JRE만, root가 아닌 사용자로
FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
WORKDIR /app
COPY --from=backend /app/app.jar app.jar
USER app
EXPOSE 8080
# 컨테이너 메모리 한도(deploy/compose.yaml의 mem_limit)의 50%까지 힙으로. JVM 기본값 25%는 작은 컨테이너에서 너무 적고,
# 75%는 힙 밖 메모리(클래스 정보·JIT 코드 등, 측정하니 약 240MB로 거의 일정)가 들어갈 자리가 모자라 한도를 넘으면 커널이 앱을 끈다
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=50", "-jar", "app.jar"]
