package com.example.job.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record JobSeedItem(
        @NotBlank @Size(max = 512) String title,
        @Size(max = 8000) String description,
        @Size(max = 256) String location,
        @Size(max = 64) String jobType,
        Integer salaryMin,
        Integer salaryMax,
        @Size(max = 128) String industry,
        @Size(max = 128) String industryCategory,
        Long clickCount) {
}
