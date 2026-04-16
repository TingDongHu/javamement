package com.example.job.dto;

/** 雇主只读查看候选人资料与简历摘要 */
public record EmployerCandidatePreviewDto(
        long userId,
        String displayName,
        String email,
        String expectedCity,
        String expectedIndustry,
        String yearsExperience,
        Integer expectedSalaryMin,
        Integer expectedSalaryMax,
        String resumeTitle,
        String resumeSummary,
        String resumeFullText) {}
