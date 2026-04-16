package com.example.job.dto;

public record CandidateProfileDto(
        String expectedCity,
        String expectedIndustry,
        String yearsExperience,
        Integer expectedSalaryMin,
        Integer expectedSalaryMax) {}
