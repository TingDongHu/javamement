package com.example.job.admin;

import com.example.job.recommendation.EmbeddingBackfillService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/embeddings")
@Tag(name = "Admin embeddings")
@SecurityRequirement(name = "bearer-jwt")
public class AdminEmbeddingController {

    private final EmbeddingBackfillService embeddingBackfillService;

    public AdminEmbeddingController(EmbeddingBackfillService embeddingBackfillService) {
        this.embeddingBackfillService = embeddingBackfillService;
    }

    @PostMapping("/backfill-missing")
    @PreAuthorize("hasAnyRole('ADMIN','API')")
    @Operation(
            summary = "异步回填缺失向量的职位与候选人（调 Python POST /api/py/embed）",
            description =
                    "职位：默认仅 status=PUBLISHED 且 embedding_vector 为空；"
                            + "候选人：candidate_profiles 中 embedding_vector 为空的用户。"
                            + "完成后请按需调用 POST /api/v1/admin/recommendations/rebuild-full 刷新推荐缓存。")
    public ResponseEntity<Map<String, Object>> backfillMissing(
            @Parameter(description = "是否包含草稿/关闭等非已发布职位")
                    @RequestParam(defaultValue = "false")
                    boolean includeDraftJobs) {
        EmbeddingBackfillService.BackfillSnapshot snap =
                embeddingBackfillService.snapshotMissing(includeDraftJobs);
        embeddingBackfillService.scheduleBackfillMissingEmbeddings(includeDraftJobs);
        return ResponseEntity.accepted()
                .body(
                        Map.of(
                                "status",
                                "STARTED",
                                "includeDraftJobs",
                                includeDraftJobs,
                                "jobsToProcess",
                                snap.jobCount(),
                                "candidatesToProcess",
                                snap.candidateCount()));
    }
}
