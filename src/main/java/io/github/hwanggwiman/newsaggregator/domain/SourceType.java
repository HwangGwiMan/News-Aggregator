package io.github.hwanggwiman.newsaggregator.domain;

/**
 * 소스의 데이터 형식. 어떤 Fetcher/Adapter로 수집할지 결정한다.
 * 값을 추가/삭제하면 DB의 source_type_check 제약조건도 새 마이그레이션으로 함께 바꿔야 한다.
 */
public enum SourceType {
    RSS,
    HTML,
    API
}
