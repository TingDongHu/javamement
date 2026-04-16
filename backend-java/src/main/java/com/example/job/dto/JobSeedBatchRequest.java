package com.example.job.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record JobSeedBatchRequest(
        @NotNull @Size(min = 1, max = 200) @Valid List<JobSeedItem> jobs) {
}
