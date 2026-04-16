package com.example.job.ai;

import com.example.job.audit.AuditService;
import com.example.job.usage.UsageMeteringService;
import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "AI Job Quick Stream")
@SecurityRequirement(name = "bearer-jwt")
public class AiJobQuickStreamController {

    private static final Executor EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final JobRepository jobRepository;
    private final AiJobQuickPromptService promptService;
    private final PythonLlmClient pythonLlmClient;
    private final UsageMeteringService usageMeteringService;
    private final AuditService auditService;

    public AiJobQuickStreamController(
            JobRepository jobRepository,
            AiJobQuickPromptService promptService,
            PythonLlmClient pythonLlmClient,
            UsageMeteringService usageMeteringService,
            AuditService auditService) {
        this.jobRepository = jobRepository;
        this.promptService = promptService;
        this.pythonLlmClient = pythonLlmClient;
        this.usageMeteringService = usageMeteringService;
        this.auditService = auditService;
    }

    @PostMapping(
            value = "/job/quick/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
    @Operation(summary = "职位页快捷 AI（JD 摘要 / 面试题 / 简历建议）流式输出")
    public SseEmitter jobQuickStream(
            @AuthenticationPrincipal UserPrincipal principal, @RequestBody Map<String, Object> body) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        Long jobId = toLong(body.get("jobId"));
        String kind = body.get("kind") != null ? body.get("kind").toString().trim() : "";
        if (jobId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId required");
        }
        if (kind.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "kind required");
        }

        Job job =
                jobRepository
                        .findById(jobId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "job not found"));

        String auditAction =
                switch (kind) {
                    case "jd_summary" -> "AI_JD_SUMMARY_STREAM";
                    case "interview" -> "AI_INTERVIEW_STREAM";
                    case "resume_tips" -> "AI_RESUME_TIPS_STREAM";
                    default ->
                            throw new ResponseStatusException(
                                    HttpStatus.BAD_REQUEST, "invalid kind: " + kind);
                };

        final List<Map<String, String>> messages = promptService.buildMessages(kind, job, principal);

        SseEmitter emitter = new SseEmitter(300_000L);
        usageMeteringService.increment(String.valueOf(principal.id()), "ai_calls", 1);
        auditService.record(
                String.valueOf(principal.id()),
                principal.email(),
                auditAction,
                "job",
                String.valueOf(jobId),
                Map.of("scene", auditAction, "job_id", jobId));
        EXECUTOR.execute(
                () -> {
                    try {
                        pythonLlmClient.streamComplete(
                                messages,
                                chunk -> {
                                    try {
                                        emitter.send(
                                                SseEmitter.event()
                                                        .name("delta")
                                                        .data(Map.of("t", chunk), MediaType.APPLICATION_JSON));
                                    } catch (IOException e) {
                                        throw new UncheckedIOException(e);
                                    }
                                });
                        emitter.complete();
                    } catch (Exception e) {
                        emitter.completeWithError(e);
                    }
                });

        return emitter;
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
}
