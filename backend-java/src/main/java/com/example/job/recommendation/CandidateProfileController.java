package com.example.job.recommendation;

import com.example.job.dto.CandidateProfileDto;
import com.example.job.user.UserPrincipal;
import com.example.job.dto.UpsertCandidateProfileRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/candidate-profile")
@Tag(name = "Candidate profile")
public class CandidateProfileController {

    private final CandidateProfileService candidateProfileService;

    public CandidateProfileController(CandidateProfileService candidateProfileService) {
        this.candidateProfileService = candidateProfileService;
    }

    @GetMapping
    public CandidateProfileDto get(@AuthenticationPrincipal UserPrincipal principal) {
        return candidateProfileService.getMine(principal);
    }

    @PutMapping
    public CandidateProfileDto put(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody UpsertCandidateProfileRequest request) {
        return candidateProfileService.upsert(principal, request);
    }
}
