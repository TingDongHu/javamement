package com.example.job.recommendation;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "简历推荐请求")
public record RecommendRequest(
        @Schema(description = "简历全文", example = "5 年 Java 微服务经验")
        String resume,
        @Schema(description = "返回条数", example = "5")
        Integer topK,
        @Schema(description = "租户 ID（多租户可选）", example = "tenant-1")
        String tenantId) {
}
