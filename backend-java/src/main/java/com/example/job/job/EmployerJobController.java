package com.example.job.job;

import com.example.job.recommendation.EmployerCandidateRecommendationService;
import com.example.job.dto.JobDto;
import com.example.job.dto.RecommendCandidateCardDto;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/employer/jobs")
@Tag(name = "EmployerJobs")
public class EmployerJobController {

    private final JobService jobService;
    private final EmployerCandidateRecommendationService employerCandidateRecommendationService;

    public EmployerJobController(
            JobService jobService, EmployerCandidateRecommendationService employerCandidateRecommendationService) {
        this.jobService = jobService;
        this.employerCandidateRecommendationService = employerCandidateRecommendationService;
    }

    @GetMapping
    @Operation(summary = "本企业全部职位（含草稿/已发布/已关闭）")
    public Page<JobDto> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        return jobService.listMine(
                principal, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
    }

    @GetMapping("/{id}")
    @Operation(summary = "企业查看自己职位（含草稿）")
    public JobDto get(@PathVariable Long id, @AuthenticationPrincipal UserPrincipal principal) {
        return jobService.getForEmployer(id, principal);
    }

    @GetMapping("/{jobId}/recommended-candidates")
    @PreAuthorize("hasRole('EMPLOYER')")
    @Operation(summary = "已发布职位匹配的候选人（向量相似度，不含简历全文）")
    public List<RecommendCandidateCardDto> recommendedCandidates(
            @PathVariable Long jobId,
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "10") int top) {
        return employerCandidateRecommendationService.listForPublishedJob(jobId, principal, top);
    }
}
