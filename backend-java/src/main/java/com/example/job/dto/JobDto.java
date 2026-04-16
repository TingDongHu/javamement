package com.example.job.dto;

import com.example.job.job.JobStatus;

import java.time.Instant;

public record JobDto(
        Long id,
        String title,
        String description,
        JobStatus status,
        String companyName,
        Long companyId,
        Integer salaryMin,
        Integer salaryMax,
        String location,
        String jobType,
        String industry,
        String industryCategory,
        String industryMacro,
        Long clickCount,
        Instant publishedAt,
        Instant createdAt) {
}
