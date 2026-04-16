package com.example.job.recommendation;

import com.example.job.audit.AuditService;
import com.example.job.usage.UsageMeteringService;
import com.example.job.common.util.PiiSanitizer;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Recommend", description = "职位推荐")
@SecurityRequirement(name = "bearer-jwt")
public class RecommendController {

    private final RecommendationService recommendationService;
    private final AuditService auditService;
    private final UsageMeteringService usageMeteringService;

    @Value("${app.recommend.max-jobs:500}")
    private int maxJobs;

    public RecommendController(
            RecommendationService recommendationService,
            AuditService auditService,
            UsageMeteringService usageMeteringService) {
        this.recommendationService = recommendationService;
        this.auditService = auditService;
        this.usageMeteringService = usageMeteringService;
    }

    @PostMapping("/recommend")
    @Operation(summary = "根据简历推荐职位（调用 Python 嵌入相似度）")
    public ResponseEntity<Map<String, Object>> recommend(@RequestBody RecommendRequest request) {
        if (request.resume() == null || request.resume().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "resume 不能为空",
                    "code", "VALIDATION_ERROR"));
        }
        int topK = request.topK() != null ? request.topK() : 5;
        String tenant = request.tenantId() != null ? request.tenantId() : "_default";

        Map<String, Object> result = recommendationService.recommend(request.resume(), topK, maxJobs);

        auditService.record(
                tenant,
                "api",
                "RECOMMEND",
                "resume",
                null,
                Map.of(
                        "resume_preview", PiiSanitizer.summarizeResume(request.resume(), 80, 40),
                        "top_k", topK,
                        "result_size",
                                result.get("jobs") instanceof java.util.List<?> l ? l.size() : 0));

        usageMeteringService.increment(tenant, "recommend_calls", 1);

        Map<String, Object> out = new HashMap<>(result);
        out.put("tenant_id", tenant);
        return ResponseEntity.ok(out);
    }
}
