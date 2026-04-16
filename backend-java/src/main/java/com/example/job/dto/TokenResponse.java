package com.example.job.dto;

import com.example.job.user.UserRole;

public record TokenResponse(String token, Long userId, String email, UserRole role) {
}
