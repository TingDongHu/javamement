package com.example.job.ai;

import com.example.job.audit.AuditService;
import com.example.job.usage.UsageMeteringService;
import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.resume.Resume;
import com.example.job.resume.ResumeRepository;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRole;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "AI")
@SecurityRequirement(name = "bearer-jwt")
public class AiController {

    private final JobRepository jobRepository;
    private final ResumeRepository resumeRepository;
    private final PythonLlmClient pythonLlmClient;
    private final UsageMeteringService usageMeteringService;
    private final AuditService auditService;

    public AiController(
            JobRepository jobRepository,
            ResumeRepository resumeRepository,
            PythonLlmClient pythonLlmClient,
            UsageMeteringService usageMeteringService,
            AuditService auditService) {
        this.jobRepository = jobRepository;
        this.resumeRepository = resumeRepository;
        this.pythonLlmClient = pythonLlmClient;
        this.usageMeteringService = usageMeteringService;
        this.auditService = auditService;
    }

    @PostMapping("/jd-summary")
    @Operation(summary = "解读职位 JD")
    public Map<String, String> jdSummary(
            @AuthenticationPrincipal UserPrincipal principal, @RequestBody Map<String, Object> body) {
        requireUser(principal);
        Long jobId = toLong(body.get("jobId"));
        if (jobId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId required");
        }
        Job job = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        meterAndAudit(principal, "AI_JD_SUMMARY", jobId);
        String sys = "你是招聘顾问。用简洁中文分点总结职位：核心职责、硬性要求、加分项、薪资福利线索、潜在风险（如有）。不要编造未在 JD 中出现的信息。";
        String user = "职位标题：\n"
                + job.getTitle()
                + "\n\n职位描述：\n"
                + (job.getDescription() != null ? job.getDescription() : "");
        String out =
                pythonLlmClient.complete(
                        List.of(Map.of("role", "system", "content", sys), Map.of("role", "user", "content", user)));
        return Map.of("content", out);
    }

    @PostMapping("/resume-tips")
    @Operation(summary = "简历润色建议（结合目标职位）")
    public Map<String, String> resumeTips(
            @AuthenticationPrincipal UserPrincipal principal, @RequestBody Map<String, Object> body) {
        requireUser(principal);
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        Long jobId = toLong(body.get("jobId"));
        if (jobId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId required");
        }
        String resumeText = body.get("resumeText") != null ? body.get("resumeText").toString() : null;
        if (resumeText == null || resumeText.isBlank()) {
            resumeText = resumeRepository
                    .findByUser_Id(principal.id())
                    .map(Resume::getFullText)
                    .orElse("");
        }
        if (resumeText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resume_empty");
        }
        Job job = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        meterAndAudit(principal, "AI_RESUME_TIPS", jobId);
        String sys = "你是职业顾问。根据目标职位 JD，对候选人简历给出可执行的修改建议（条列），不要直接替候选人编造经历。";
        String user = "JD 标题：" + job.getTitle() + "\nJD：\n" + job.getDescription() + "\n\n简历：\n" + resumeText;
        String out =
                pythonLlmClient.complete(
                        List.of(Map.of("role", "system", "content", sys), Map.of("role", "user", "content", user)));
        return Map.of("content", out);
    }

    @PostMapping("/interview")
    @Operation(summary = "生成面试题与考察点")
    public Map<String, String> interview(
            @AuthenticationPrincipal UserPrincipal principal, @RequestBody Map<String, Object> body) {
        requireUser(principal);
        Long jobId = toLong(body.get("jobId"));
        if (jobId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId required");
        }
        Job job = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        meterAndAudit(principal, "AI_INTERVIEW", jobId);
        String sys = "你是技术面试官。根据职位信息列出 6～8 个面试问题，并每题一行说明考察点。使用中文。";
        String user = "职位：" + job.getTitle() + "\n描述：\n" + (job.getDescription() != null ? job.getDescription() : "");
        String out =
                pythonLlmClient.complete(
                        List.of(Map.of("role", "system", "content", sys), Map.of("role", "user", "content", user)));
        return Map.of("content", out);
    }

    private void requireUser(UserPrincipal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    private static Long toLong(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(o.toString());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void meterAndAudit(UserPrincipal principal, String action, Long jobId) {
        usageMeteringService.increment(String.valueOf(principal.id()), "ai_calls", 1);
        auditService.record(
                String.valueOf(principal.id()),
                principal.email(),
                action,
                "job",
                String.valueOf(jobId),
                Map.of("scene", action, "job_id", jobId));
    }
}
