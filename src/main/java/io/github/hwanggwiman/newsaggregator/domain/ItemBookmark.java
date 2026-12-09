package io.github.hwanggwiman.newsaggregator.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;

/**
 * 기사 즐겨찾기 (Flyway V8 {@code item_bookmark}). 기사 하나에 하나뿐이라 기사 id가 곧 기본 키다.
 *
 * <p>{@link Item}과 연관관계를 맺지 않고 id만 둔다. 이 엔티티가 있는 이유는 기사 목록 JPQL에서
 * {@code left join ItemBookmark b on b.itemId = i.id}로 표를 이어 쓰기 위해서다(JPQL은 엔티티로 매핑한 표만 다룬다).
 * 추가·해제는 동시 요청에도 안전하도록 리포지토리의 쿼리 한 문장으로 하고, 이 엔티티를 저장하지는 않는다.
 *
 * <p>{@code displayAt}은 기사의 표시 시각을 즐겨찾기할 때 복사해 둔 값이다. "즐겨찾기만" 목록을 이 표의 인덱스
 * 순서로 읽기 위해서다(이유는 V8 주석). 기사는 저장한 뒤 바뀌지 않으므로 어긋나지 않는다.
 *
 * <p>한 번 만들면 바뀌지 않는 행이라 {@link BaseTimeEntity}(updated_at)를 상속하지 않는다.
 */
@Entity
@Table(name = "item_bookmark")
public class ItemBookmark {

    @Id
    @Column(name = "item_id")
    private Long itemId;

    @Column(name = "display_at", nullable = false)
    private Instant displayAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** JPA 전용. */
    protected ItemBookmark() {
    }

    public ItemBookmark(Long itemId, Instant displayAt, Instant createdAt) {
        this.itemId = Objects.requireNonNull(itemId, "itemId");
        this.displayAt = Objects.requireNonNull(displayAt, "displayAt");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public Long getItemId() {
        return itemId;
    }

    public Instant getDisplayAt() {
        return displayAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
