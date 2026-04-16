package com.example.job.job;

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
@Table(name = "job_similar_job")
@IdClass(JobSimilarJobKey.class)
@Getter
@Setter
@NoArgsConstructor
public class JobSimilarJob {

    @Id
    @Column(name = "source_job_id", nullable = false)
    private Long sourceJobId;

    @Id
    @Column(name = "target_job_id", nullable = false)
    private Long targetJobId;

    @Column(nullable = false)
    private double score;

    @Column(nullable = false)
    private int rank;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();
}
