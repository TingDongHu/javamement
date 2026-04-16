package com.example.job.admin;

import com.example.job.dto.JobSeedBatchRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/seed")
@Tag(name = "Seed", description = "批量职位入库（需 X-API-Key，与 app.security.api-key 一致）")
@SecurityRequirement(name = "apiKey")
public class JobSeedController {

    private final JobSeedService jobSeedService;

    public JobSeedController(JobSeedService jobSeedService) {
        this.jobSeedService = jobSeedService;
    }

    @PostMapping("/jobs")
    @PreAuthorize("hasAuthority('ROLE_API')")
    @Operation(summary = "批量写入已发布职位（每批最多 200 条）")
    public ResponseEntity<Map<String, Object>> seed(@Valid @RequestBody JobSeedBatchRequest request) {
        int saved = jobSeedService.importPublishedJobs(request.jobs());
        return ResponseEntity.ok(
                Map.of("saved", saved, "batchSize", request.jobs().size()));
    }

    @DeleteMapping("/jobs")
    @PreAuthorize("hasAuthority('ROLE_API')")
    @Operation(summary = "删除种子企业「多行业职位库」下全部职位（重新生成前清空）")
    public ResponseEntity<Map<String, Integer>> clearSeedJobs() {
        int deleted = jobSeedService.deleteSeedCompanyJobs();
        return ResponseEntity.ok(Map.of("deleted", deleted));
    }
}
