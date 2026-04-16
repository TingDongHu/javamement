package com.example.job.recommendation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "recommendation_rebuild_run")
@Getter
@Setter
@NoArgsConstructor
public class RecommendationRebuildRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(nullable = false, length = 32)
    private String status = "RUNNING";

    @Column(columnDefinition = "text")
    private String message;

    @Column(name = "job_similar_rows")
    private Integer jobSimilarRows;

    @Column(name = "candidate_rec_rows")
    private Integer candidateRecRows;
}
