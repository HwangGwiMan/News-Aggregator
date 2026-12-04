package io.github.hwanggwiman.newsaggregator.domain;

/**
 * 소스의 데이터 형식. 어떤 Fetcher/Adapter로 수집할지 결정한다.
 * 값을 추가/삭제하면 DB의 source_type_check 제약조건도 새 마이그레이션으로 함께 바꿔야 한다.
 */
public enum SourceType {
    /** 피드는 사이트가 자동 구독용으로 내놓은 것이라 robots.txt를 보지 않는다(피드 리더의 관례). */
    RSS(false),
    /** 사이트가 예상하지 않은 방식으로 페이지를 긁으므로 robots.txt를 따른다. */
    HTML(true),
    /** 아직 Adapter가 없다. 구현할 때 다시 정하되, 기본은 사이트의 의사를 따르는 쪽으로 둔다. */
    API(true);

    private final boolean respectsRobotsTxt;

    SourceType(boolean respectsRobotsTxt) {
        this.respectsRobotsTxt = respectsRobotsTxt;
    }

    /** 수집하기 전에 robots.txt가 허용하는지 확인해야 하는 유형인지. */
    public boolean respectsRobotsTxt() {
        return respectsRobotsTxt;
    }
}
