package io.github.hwanggwiman.newsaggregator.domain;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

/**
 * 생성/수정 시각을 자동으로 채우는 공통 부모 클래스.
 * Spring Data JPA Auditing이 저장 직전에 값을 넣는다. (활성화는 config.JpaAuditingConfig)
 */
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseTimeEntity {

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * 행의 컬럼이 아닌 값(소스 라벨 같은 @ElementCollection)만 바뀌었을 때 수정 시각을 갱신하게 한다.
     *
     * <p>컬렉션만 바뀌면 Hibernate는 이 행을 UPDATE하지 않으므로 Auditing의 @PreUpdate도 불리지 않는다.
     * 값을 하나 바꿔 행을 "바뀜"으로 만들면 UPDATE가 나가고, 저장 직전에 Auditing이 같은 Clock으로 값을 다시 채운다.
     */
    protected void touch(Instant now) {
        this.updatedAt = now;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
