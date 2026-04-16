package com.example.job.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RecommendJobScoreDto(
        @JsonProperty("job_id") Long jobId,
        String title,
        double score) {
}
