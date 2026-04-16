package com.example.job.dto;

import java.time.Instant;

public record ConversationSummaryDto(
        Long conversationId,
        Long applicationId,
        Long jobId,
        String jobTitle,
        String peerEmail,
        Instant lastMessageAt) {}
