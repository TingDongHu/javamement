package com.example.job.dto;

import com.example.job.user.UserRole;

public record UserProfileDto(Long id, String email, String displayName, UserRole role) {
}
