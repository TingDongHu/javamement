package com.example.job.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateCompanyRequest(@NotBlank @Size(max = 256) String name, String description) {
}
