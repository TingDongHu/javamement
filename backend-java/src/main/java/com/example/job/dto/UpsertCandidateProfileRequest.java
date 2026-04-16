package com.example.job.dto;

public record UpsertCandidateProfileRequest(
        String expectedCity,
        String expectedIndustry,
        String yearsExperience,
        Integer expectedSalaryMin,
        Integer expectedSalaryMax) {}
