package com.example.job.application;

import com.example.job.dto.ApplicationDto;
import com.example.job.dto.ApplyRequest;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Applications")
public class ApplicationController {

    private final ApplicationService applicationService;

    public ApplicationController(ApplicationService applicationService) {
        this.applicationService = applicationService;
    }

    @PostMapping("/jobs/{jobId}/applications")
    public ApplicationDto apply(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long jobId,
            @RequestBody(required = false) ApplyRequest request) {
        return applicationService.apply(principal, jobId, request);
    }

    @GetMapping("/me/applications")
    public List<ApplicationDto> myApplications(@AuthenticationPrincipal UserPrincipal principal) {
        return applicationService.myApplications(principal);
    }

    @GetMapping("/employer/jobs/{jobId}/applications")
    public List<ApplicationDto> employerList(
            @AuthenticationPrincipal UserPrincipal principal, @PathVariable Long jobId) {
        return applicationService.listForEmployerJob(principal, jobId);
    }

    @PatchMapping("/employer/applications/{applicationId}")
    public ApplicationDto patchStatus(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable Long applicationId,
            @RequestBody Map<String, String> body) {
        ApplicationStatus st = ApplicationStatus.valueOf(body.get("status"));
        return applicationService.updateStatus(principal, applicationId, st);
    }
}
