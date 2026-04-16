package com.example.job.admin;

import com.example.job.recommendation.RecommendationRebuildRun;
import com.example.job.recommendation.RecommendationRebuildScope;
import com.example.job.recommendation.RecommendationRefreshService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/recommendations")
@Tag(name = "Admin recommendations")
@SecurityRequirement(name = "bearer-jwt")
public class AdminRecommendationController {

    private final RecommendationRefreshService recommendationRefreshService;

    public AdminRecommendationController(RecommendationRefreshService recommendationRefreshService) {
        this.recommendationRefreshService = recommendationRefreshService;
    }

    @PostMapping("/rebuild-full")
    @PreAuthorize("hasAnyRole('ADMIN','API')")
    @Operation(summary = "异步全量重建推荐缓存（ADMIN 或 X-API-Key）；scope 控制重建范围")
    public ResponseEntity<Map<String, Object>> rebuildFull(
            @Parameter(
                            description =
                                    "both=两表均清并重算（job_similar_job + candidate_job_recommendation，不含雇主表）；"
                                            + "similar=仅 job_similar_job；candidate=仅 candidate_job_recommendation；"
                                            + "employer=仅 employer_job_candidate_recommendation（Java 内向量 Top-K，需职位与候选人已回填 embedding）")
                    @RequestParam(defaultValue = "both")
                    String scope) {
        RecommendationRebuildScope s = RecommendationRebuildScope.fromParam(scope);
        long id = recommendationRefreshService.scheduleFullRebuild(s);
        return ResponseEntity.accepted()
                .body(Map.of("runId", id, "status", "STARTED", "scope", s.name().toLowerCase()));
    }

    @PostMapping("/clear-caches")
    @PreAuthorize("hasAnyRole('ADMIN','API')")
    @Operation(summary = "仅清空推荐缓存表（不重算）；与全量任务互斥")
    public ResponseEntity<Map<String, Object>> clearCaches(
            @Parameter(description = "both | similar | candidate | employer")
                    @RequestParam(defaultValue = "both")
                    String scope) {
        RecommendationRebuildScope s = RecommendationRebuildScope.fromParam(scope);
        recommendationRefreshService.clearCaches(s);
        return ResponseEntity.ok(Map.of("status", "cleared", "scope", s.name().toLowerCase()));
    }

    @PostMapping("/recompute-job/{jobId}")
    @PreAuthorize("hasAnyRole('ADMIN','API')")
    @Operation(summary = "单职位相似增量（已发布职位；基于 embedding_vector 在 Java 内全库 Top-K 写库）")
    public ResponseEntity<Map<String, Object>> recomputeJob(@PathVariable long jobId) {
        recommendationRefreshService.recomputeForJob(jobId);
        return ResponseEntity.ok(Map.of("status", "ok", "jobId", jobId));
    }

    @PostMapping("/recompute-user/{userId}")
    @PreAuthorize("hasAnyRole('ADMIN','API')")
    @Operation(summary = "单用户候选人职位推荐增量（调 Python recommend 写库）")
    public ResponseEntity<Map<String, Object>> recomputeUser(@PathVariable long userId) {
        recommendationRefreshService.recomputeForUser(userId);
        return ResponseEntity.ok(Map.of("status", "ok", "userId", userId));
    }

    @GetMapping("/rebuild-status/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','API')")
    @Operation(summary = "查询某次重建任务状态")
    public RecommendationRebuildRun rebuildStatus(@PathVariable long id) {
        return recommendationRefreshService.getRun(id);
    }

    @GetMapping("/rebuild-status")
    @PreAuthorize("hasAnyRole('ADMIN','API')")
    @Operation(summary = "最近一次重建任务状态")
    public RecommendationRebuildRun latestRebuildStatus() {
        return recommendationRefreshService.getLatestRun();
    }
}
