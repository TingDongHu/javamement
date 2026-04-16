package com.example.job.ai;

import com.example.job.audit.AuditService;
import com.example.job.usage.UsageMeteringService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "Public AI")
public class PublicAiController {

    private final PythonLlmClient pythonLlmClient;
    private final PublicAiRateLimiter rateLimiter;
    private final UsageMeteringService usageMeteringService;
    private final AuditService auditService;

    public PublicAiController(
            PythonLlmClient pythonLlmClient,
            PublicAiRateLimiter rateLimiter,
            UsageMeteringService usageMeteringService,
            AuditService auditService) {
        this.pythonLlmClient = pythonLlmClient;
        this.rateLimiter = rateLimiter;
        this.usageMeteringService = usageMeteringService;
        this.auditService = auditService;
    }

    @PostMapping("/public-assistant")
    @Operation(summary = "公开招聘顾问（无需登录，限流）")
    public Map<String, String> publicAssistant(
            @RequestBody Map<String, Object> body, HttpServletRequest request) {
        String msg = body.get("message") != null ? body.get("message").toString().trim() : "";
        if (msg.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message required");
        }
        if (msg.length() > 8000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message too long");
        }
        String sessionId = body.get("sessionId") != null ? body.get("sessionId").toString() : "anon";
        String ip = clientIp(request);
        String rateKey = ip + ":" + sessionId;
        if (!rateLimiter.allow(rateKey)) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited");
        }
        usageMeteringService.increment("_public", "PUBLIC_AI", 1);
        auditService.record(
                "_public",
                "anon:" + rateKey,
                "PUBLIC_AI_PUBLIC_ASSISTANT",
                "chat",
                sessionId,
                Map.of("ip", ip, "len", msg.length()));

        String sys =
                "你是招聘网站上的职业顾问助手。用简洁中文回答用户关于求职、简历、面试、岗位理解的问题。"
                        + "不要编造法律或政策细节；不协助违法、歧视或骚扰行为。若问题与招聘无关，可简短引导回求职场景。";
        String out =
                pythonLlmClient.complete(
                        List.of(Map.of("role", "system", "content", sys), Map.of("role", "user", "content", msg)));
        return Map.of("content", out);
    }

    private static String clientIp(HttpServletRequest request) {
        String x = request.getHeader("X-Forwarded-For");
        if (x != null && !x.isBlank()) {
            return x.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
