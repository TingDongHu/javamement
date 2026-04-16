package com.example.job.resume;

import com.example.job.dto.ResumeDto;
import com.example.job.dto.UpsertResumeRequest;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/me/resume")
@Tag(name = "Resume")
public class ResumeController {

    private final ResumeService resumeService;

    public ResumeController(ResumeService resumeService) {
        this.resumeService = resumeService;
    }

    @GetMapping
    public ResumeDto get(@AuthenticationPrincipal UserPrincipal principal) {
        return resumeService.getMine(principal);
    }

    @PutMapping
    public ResumeDto upsert(
            @AuthenticationPrincipal UserPrincipal principal, @RequestBody UpsertResumeRequest request) {
        return resumeService.upsert(principal, request);
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResumeDto upload(
            @AuthenticationPrincipal UserPrincipal principal, @RequestPart("file") MultipartFile file) {
        return resumeService.uploadFile(principal, file);
    }
}
