package com.example.job.job;

import com.example.job.recommendation.RecommendationCacheService;
import com.example.job.dto.CreateJobRequest;
import com.example.job.dto.JobDto;
import com.example.job.dto.JobFacetsDto;
import com.example.job.dto.RecommendJobCardDto;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/jobs")
@Tag(name = "Jobs")
public class JobController {

    private final JobService jobService;
    private final RecommendationCacheService recommendationCacheService;

    public JobController(JobService jobService, RecommendationCacheService recommendationCacheService) {
        this.jobService = jobService;
        this.recommendationCacheService = recommendationCacheService;
    }

    @GetMapping
    @Operation(summary = "公开职位列表（已发布）")
    public Page<JobDto> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) Integer salaryMin,
            @RequestParam(required = false) Integer salaryMax,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String industryCategory,
            @RequestParam(required = false) String industryMacro,
            @RequestParam(required = false) String jobType,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return jobService.listPublished(
                keyword,
                location,
                salaryMin,
                salaryMax,
                industry,
                industryCategory,
                industryMacro,
                jobType,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "publishedAt", "createdAt")));
    }

    @GetMapping("/hot")
    @Operation(summary = "热门职位（按点击量）")
    public List<JobDto> hot(@RequestParam(defaultValue = "8") int size) {
        return jobService.listHot(size);
    }

    @GetMapping("/facets")
    @Operation(summary = "已发布职位的城市/行业大类/职位类型去重列表")
    public JobFacetsDto facets() {
        return jobService.facets();
    }

    @GetMapping("/{id}")
    @Operation(summary = "公开职位详情")
    public JobDto get(@PathVariable Long id) {
        return jobService.getPublic(id);
    }

    @GetMapping("/{id}/similar")
    @Operation(summary = "预计算相似职位（仅已发布目标职位；无缓存时为空列表）")
    public List<RecommendJobCardDto> similar(
            @PathVariable Long id, @RequestParam(defaultValue = "8") int top) {
        return recommendationCacheService.listSimilarJobs(id, top);
    }

    @PostMapping
    @Operation(summary = "创建职位（草稿）")
    public JobDto create(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody CreateJobRequest request) {
        return jobService.create(principal, request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "更新职位")
    public JobDto update(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long id,
            @Valid @RequestBody CreateJobRequest request) {
        return jobService.update(principal, id, request);
    }

    @PostMapping("/{id}/publish")
    @Operation(summary = "发布职位")
    public JobDto publish(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return jobService.publish(principal, id);
    }

    @PostMapping("/{id}/close")
    @Operation(summary = "关闭职位")
    public JobDto close(@AuthenticationPrincipal UserPrincipal principal, @PathVariable Long id) {
        return jobService.close(principal, id);
    }
}
