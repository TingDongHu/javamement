package com.example.job.recommendation;

import com.example.job.dto.EmployerCandidatePreviewDto;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/employer/candidates")
@Tag(name = "EmployerCandidates")
public class EmployerCandidateController {

    private final EmployerCandidatePreviewService employerCandidatePreviewService;

    public EmployerCandidateController(EmployerCandidatePreviewService employerCandidatePreviewService) {
        this.employerCandidatePreviewService = employerCandidatePreviewService;
    }

    @GetMapping("/{userId}/preview")
    @PreAuthorize("hasRole('EMPLOYER')")
    @Operation(summary = "只读查看候选人资料与简历（需与本公司有推荐或投递关系）")
    public EmployerCandidatePreviewDto preview(
            @PathVariable Long userId, @AuthenticationPrincipal UserPrincipal principal) {
        return employerCandidatePreviewService.preview(userId, principal);
    }
}
