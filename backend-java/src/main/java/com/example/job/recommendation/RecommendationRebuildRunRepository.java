package com.example.job.recommendation;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RecommendationRebuildRunRepository extends JpaRepository<RecommendationRebuildRun, Long> {

    Optional<RecommendationRebuildRun> findFirstByOrderByIdDesc();
}
