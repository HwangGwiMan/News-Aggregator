package io.github.hwanggwiman.newsaggregator.repository;

import io.github.hwanggwiman.newsaggregator.domain.Source;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceRepository extends JpaRepository<Source, Long> {
}
