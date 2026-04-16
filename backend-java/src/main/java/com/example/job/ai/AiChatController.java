package com.example.job.ai;

import com.example.job.dto.ChatTurnRequest;
import com.example.job.user.UserPrincipal;
import com.example.job.dto.ChatTurnResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

@RestController
@RequestMapping("/api/v1/ai")
@Tag(name = "AI Chat")
public class AiChatController {

    private static final Executor STREAM_EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final AiChatService aiChatService;
    private final PublicAiRateLimiter rateLimiter;

    public AiChatController(AiChatService aiChatService, PublicAiRateLimiter rateLimiter) {
        this.aiChatService = aiChatService;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/chat/turn")
    @Operation(summary = "多轮对话一轮（上下文由服务端拼装，LLM 走 Python）")
    public ResponseEntity<ChatTurnResponse> chatTurn(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody ChatTurnRequest body,
            HttpServletRequest request) {
        String ip = clientIp(request);
        String rateKey = rateKey(principal, body, ip);
        if (!rateLimiter.allow(rateKey)) {
            throw new ResponseStatusException(
                    org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "rate_limited");
        }
        ChatTurnResponse out = aiChatService.chatTurn(body, principal, ip, rateKey);
        return ResponseEntity.ok(out);
    }

    @PostMapping(
            value = "/chat/turn/stream",
            produces = MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8")
    @Operation(summary = "多轮对话一轮（SSE 流式，收尾后前端可做 Markdown 渲染）")
    public SseEmitter chatTurnStream(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestBody ChatTurnRequest body,
            HttpServletRequest request) {
        String ip = clientIp(request);
        String rateKey = rateKey(principal, body, ip);
        if (!rateLimiter.allow(rateKey)) {
            throw new ResponseStatusException(
                    org.springframework.http.HttpStatus.TOO_MANY_REQUESTS, "rate_limited");
        }
        AiChatService.StreamTurnPrep prep = aiChatService.prepareStreamTurn(body, principal, rateKey);
        SseEmitter emitter = new SseEmitter(300_000L);
        STREAM_EXECUTOR.execute(() -> aiChatService.runStreamRound(prep, principal, rateKey, body, emitter));
        return emitter;
    }

    private static String rateKey(UserPrincipal principal, ChatTurnRequest body, String ip) {
        if (principal != null) {
            return "u:" + principal.id();
        }
        String sid = body.deviceSessionId() != null ? body.deviceSessionId() : "x";
        return "ip:" + ip + ":s:" + sid.hashCode();
    }

    private static String clientIp(HttpServletRequest request) {
        String x = request.getHeader("X-Forwarded-For");
        if (x != null && !x.isBlank()) {
            return x.split(",")[0].trim();
        }
        return request.getRemoteAddr() != null ? request.getRemoteAddr() : "unknown";
    }
}
