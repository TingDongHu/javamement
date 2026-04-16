package com.example.job.dto;

import com.example.job.application.ApplicationStatus;

import java.time.Instant;

public record ApplicationDto(
        Long id,
        Long jobId,
        String jobTitle,
        Long candidateId,
        String candidateEmail,
        ApplicationStatus status,
        Instant createdAt) {
}
