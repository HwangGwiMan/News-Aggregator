package io.github.hwanggwiman.newsaggregator.dto;

import io.github.hwanggwiman.newsaggregator.domain.SourceLabels;
import io.github.hwanggwiman.newsaggregator.dto.validation.ItemCursorFormat;
import io.github.hwanggwiman.newsaggregator.dto.validation.LabelFormat;
import io.github.hwanggwiman.newsaggregator.dto.validation.SearchQueryFormat;
import io.github.hwanggwiman.newsaggregator.service.ItemQueryService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/**
 * 기사 목록 조회 조건 (쿼리 파라미터 `?sourceId=&label=&bookmarked=&q=&cursor=&size=`).
 *
 * <p>쿼리 파라미터를 @ModelAttribute record로 묶어 받는 이유: 범위 오류(@Min/@Max), 커서 형식 오류,
 * 숫자가 아닌 값(타입 변환 실패)이 모두 같은 예외(MethodArgumentNotValidException)로 모여서,
 * 본문 검증과 똑같은 `errors: [{field, message}]` 형식으로 응답된다.
 *
 * <p>record는 생성자로 값을 받으므로 형식 오류가 하나라도 있으면 객체를 만들지 못해 나머지 검증은 실행되지 않는다.
 * 그래서 형식 오류가 먼저 보고되고, 그것을 고치면 범위/커서 오류가 보고된다.
 *
 * @param sourceId 이 소스의 기사만. 없으면 전체 (없는 소스면 빈 목록)
 * @param label    이 라벨이 붙은 소스의 기사만. 공백은 라벨처럼 정리한다. 없거나 비었으면 전체 (없는 라벨이면 빈 목록)
 * @param bookmarked true면 즐겨찾기한 기사만. false·없음·빈 값은 조건 없음("즐겨찾기 안 한 것만"은 쓸 일이 없다).
 *                   true/false 말고도 스프링이 읽는 값(yes/no, on/off, 1/0)을 받고, 그 밖의 값은 형식 오류(400)
 * @param q        검색어. 공백으로 나눈 단어가 모두 제목이나 요약에 들어 있는 기사만. 없거나 비었으면 검색하지 않음
 * @param cursor   이전 응답의 nextCursor. 없거나 비었으면 첫 페이지
 * @param size     한 페이지 개수. 없으면 기본값
 */
public record ItemListRequest(
        Long sourceId,
        @LabelFormat String label,
        Boolean bookmarked,
        @SearchQueryFormat String q,
        @ItemCursorFormat String cursor,
        @Min(1) @Max(ItemQueryService.MAX_PAGE_SIZE) Integer size) {

    public int pageSize() {
        return size == null ? ItemQueryService.DEFAULT_PAGE_SIZE : size;
    }

    /** 정리한 라벨. 조건이 없으면 null. */
    public String labelFilter() {
        String normalized = SourceLabels.normalize(label);
        return normalized == null || normalized.isEmpty() ? null : normalized;
    }

    public boolean bookmarkedOnly() {
        return Boolean.TRUE.equals(bookmarked);
    }

    /** 검증(@SearchQueryFormat)을 통과한 뒤에 부른다. 검색하지 않으면 null. */
    public SearchTerms search() {
        return SearchTerms.parse(q);
    }

    /** 검증(@ItemCursorFormat)을 통과한 뒤에 부른다. 첫 페이지면 null. */
    public ItemCursor after() {
        return cursor == null || cursor.isBlank() ? null : ItemCursor.decode(cursor);
    }
}
