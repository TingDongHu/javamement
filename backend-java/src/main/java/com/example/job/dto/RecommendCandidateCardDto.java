package com.example.job.dto;

public record RecommendCandidateCardDto(
        long userId,
        String email,
        String displayName,
        double score,
        String expectedCity,
        String yearsExperience) {}
