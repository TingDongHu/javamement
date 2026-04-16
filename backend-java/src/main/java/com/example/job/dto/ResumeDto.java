package com.example.job.dto;

public record ResumeDto(
        Long id,
        String title,
        String summaryText,
        String fullText,
        String fileStorageKey,
        String mimeType,
        Boolean hasUploadedFile) {
}
