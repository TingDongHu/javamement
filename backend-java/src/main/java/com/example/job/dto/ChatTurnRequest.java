package com.example.job.dto;

import java.util.Map;

public record ChatTurnRequest(
        String conversationId,
        String surface,
        Map<String, Object> pageContext,
        Long jobId,
        Boolean includeResume,
        String message,
        String deviceSessionId) {}
