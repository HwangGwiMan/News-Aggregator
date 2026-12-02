# News-Aggregator

여러 뉴스 소스의 게시글을 수집해서 한곳에 모아 보여주는 개인 프로젝트.
학습 목적도 겸하므로, 구현할 때 **왜 그렇게 하는지 짧게 설명**해 줄 것.

## 기술 스택
- 백엔드: Spring Boot + Spring Data JPA
- DB: PostgreSQL
- DB 마이그레이션: **Flyway** (Liquibase 검토 후 Flyway로 결정 — SQL 기반이라 단순하고 PostgreSQL 단일 DB에 충분)
- 프론트엔드(예정): Vue 3
- 미정: Java 버전, 빌드 도구(Gradle/Maven) → 프로젝트 생성 시 확인 후 이 문서에 기록

## 아키텍처: 수집 파이프라인
```
Dispatcher → Fetcher → Adapter → Normalizer → Item 저장
```
- **Dispatcher**: 어떤 소스를 언제 수집할지 결정하고 작업을 분배
- **Fetcher**: 소스에서 원본 데이터(RSS/HTML/API 응답)를 가져옴
- **Adapter**: 소스별 형식을 공통 모델로 변환 (소스 추가 = Adapter 추가)
- **Normalizer**: URL 정규화, 중복 판별 키 생성 등 데이터 정리
- **Item 저장**: 정규화된 기사를 DB에 저장 (중복 방지)

각 단계는 인터페이스로 분리해서 독립적으로 테스트할 수 있게 유지한다.

## 현재 상태
- 저장소 초기 상태 (README만 있음)
- 다음 작업 후보:
  1. Spring Boot 프로젝트 생성 + PostgreSQL/Flyway 연결
  2. 도메인 모델/JPA 엔티티 스캐폴딩 (Source, Item 등) + Flyway V1 마이그레이션
  3. URL 정규화(Normalizer) 구현 + 단위 테스트

## 규칙
- 스키마 변경은 반드시 Flyway 마이그레이션 파일로 (`ddl-auto`로 스키마 생성 금지, `validate`만 사용)
- 이미 적용된 마이그레이션 파일은 수정하지 않고 새 버전을 추가
- 큰 작업은 **코드 작성 전에 계획부터** 보여주고 확인받기
- 작업 단위는 작게, 기능 하나마다 테스트 포함
- 커밋은 요청할 때만

## 환경
- Windows 개발 환경 (Git, SourceTree 사용)
- 원격 저장소: https://github.com/HwangGwiMan/News-Aggregator (기본 브랜치 `main`)
