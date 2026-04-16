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
@Table(name = "employer_job_candidate_recommendation")
@IdClass(EJCRId.class)
@Getter
@Setter
@NoArgsConstructor
public class EmployerJobCandidateRecommendation {

    @Id
    @Column(name = "job_id", nullable = false)
    private Long jobId;

    @Id
    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private double score;

    @Column(nullable = false)
    private int rank;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
