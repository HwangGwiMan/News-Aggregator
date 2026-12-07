package io.github.hwanggwiman.newsaggregator.dto;

/**
 * 라벨 하나와 그 라벨이 붙은 소스 수 (`GET /api/labels`). 꺼진 소스도 센다.
 *
 * @param name        라벨 이름
 * @param sourceCount 이 라벨이 붙은 소스 수 (1 이상: 아무 소스에도 없는 라벨은 목록에 나오지 않는다)
 */
public record LabelResponse(String name, long sourceCount) {
}
