package com.example.job.recommendation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "candidate_job_recommendation")
@IdClass(CandidateJobRecommendationKey.class)
@Getter
@Setter
@NoArgsConstructor
public class CandidateJobRecommendation {

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Id
    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Column(nullable = false)
    private double score;

    @Column(nullable = false)
    private int rank;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
