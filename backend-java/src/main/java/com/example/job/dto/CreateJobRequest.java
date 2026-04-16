package com.example.job.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateJobRequest(
        @NotBlank @Size(max = 512) String title,
        String description,
        Integer salaryMin,
        Integer salaryMax,
        String location,
        String jobType,
        String industry,
        String industryCategory) {
}
