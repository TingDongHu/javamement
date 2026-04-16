package com.example.job.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record RecommendJobCardDto(
        @JsonProperty("job_id") Long jobId,
        String title,
        double score,
        String companyName,
        String location,
        Integer salaryMin,
        Integer salaryMax,
        String jobType,
        String industryMacro) {
}
