package com.example.job.dto;

import java.time.Instant;

public record JobMessageDto(Long id, Long senderUserId, String body, Instant createdAt, Instant readAt) {}
