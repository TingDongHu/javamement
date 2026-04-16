package com.example.job.recommendation;

import java.io.Serializable;
import java.util.Objects;

/** Composite PK for {@link EmployerJobCandidateRecommendation}. */
public class EJCRId implements Serializable {

    private Long jobId;
    private Long userId;

    public EJCRId() {}

    public EJCRId(Long jobId, Long userId) {
        this.jobId = jobId;
        this.userId = userId;
    }

    public Long getJobId() {
        return jobId;
    }

    public void setJobId(Long jobId) {
        this.jobId = jobId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        EJCRId ejcrId = (EJCRId) o;
        return Objects.equals(jobId, ejcrId.jobId) && Objects.equals(userId, ejcrId.userId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(jobId, userId);
    }
}
