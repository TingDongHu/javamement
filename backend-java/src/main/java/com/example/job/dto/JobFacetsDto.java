package com.example.job.dto;

import java.util.List;

public record JobFacetsDto(
        List<String> locations,
        List<String> industryCategories,
        List<String> industryMacros,
        List<String> jobTypes) {}
