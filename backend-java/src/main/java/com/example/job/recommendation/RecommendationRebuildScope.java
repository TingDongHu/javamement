package com.example.job.recommendation;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * 管理员全量重建 / 清库 的作用范围：职位相似表、候选人推荐表、雇主侧职位-候选人表或组合。
 */
public enum RecommendationRebuildScope {
    BOTH,
    /** 仅 {@code job_similar_job} */
    SIMILAR,
    /** 仅 {@code candidate_job_recommendation} */
    CANDIDATE,
    /** 仅 {@code employer_job_candidate_recommendation}（按已发布职位逐条调 Python） */
    EMPLOYER;

    public static RecommendationRebuildScope fromParam(String raw) {
        if (raw == null || raw.isBlank()) {
            return BOTH;
        }
        return switch (raw.trim().toLowerCase()) {
            case "both" -> BOTH;
            case "similar", "job_similar" -> SIMILAR;
            case "candidate", "candidates" -> CANDIDATE;
            case "employer", "employer_candidate", "ejcr" -> EMPLOYER;
            default ->
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "invalid_scope_use_both_similar_candidate_or_employer");
        };
    }
}
