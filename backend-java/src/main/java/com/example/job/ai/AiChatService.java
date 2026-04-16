package com.example.job.ai;

import com.example.job.audit.AuditService;
import com.example.job.usage.UsageMeteringService;
import com.example.job.dto.ChatTurnRequest;
import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.resume.Resume;
import com.example.job.resume.ResumeRepository;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import com.example.job.dto.ChatTurnResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class AiChatService {

    private static final int DESC_MAX = 12000;

    public record StreamTurnPrep(
            long conversationDbId, UUID publicConvId, List<Map<String, String>> llmMessages) {}

    private final AiConversationRepository conversationRepository;
    private final AiMessageRepository messageRepository;
    private final JobRepository jobRepository;
    private final ResumeRepository resumeRepository;
    private final UserRepository userRepository;
    private final PythonLlmClient pythonLlmClient;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;
    private final UsageMeteringService usageMeteringService;
    private final TransactionTemplate transactionTemplate;

    @Value("${app.ai.chat-session-pepper:${app.jwt.secret:dev}}")
    private String sessionPepper;

    @Value("${app.ai.resume-max-chars:80000}")
    private int resumeMaxChars;

    @Value("${app.ai.user-message-max-chars:8000}")
    private int userMessageMaxChars;

    @Value("${app.ai.max-llm-messages:24}")
    private int maxLlmMessages;

    public AiChatService(
            AiConversationRepository conversationRepository,
            AiMessageRepository messageRepository,
            JobRepository jobRepository,
            ResumeRepository resumeRepository,
            UserRepository userRepository,
            PythonLlmClient pythonLlmClient,
            ObjectMapper objectMapper,
            AuditService auditService,
            UsageMeteringService usageMeteringService,
            TransactionTemplate transactionTemplate) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.jobRepository = jobRepository;
        this.resumeRepository = resumeRepository;
        this.userRepository = userRepository;
        this.pythonLlmClient = pythonLlmClient;
        this.objectMapper = objectMapper;
        this.auditService = auditService;
        this.usageMeteringService = usageMeteringService;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional
    public ChatTurnResponse chatTurn(
            ChatTurnRequest req, UserPrincipal principal, String clientIp, String rateKey) {
        String msg = req.message() != null ? req.message().trim() : "";
        if (msg.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message required");
        }
        if (msg.length() > userMessageMaxChars) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message too long");
        }
        String surface = req.surface() != null ? req.surface().trim() : "";
        if (!surface.equals("sidebar") && !surface.equals("jd_qa") && !surface.equals("resume")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid surface");
        }
        if ("jd_qa".equals(surface) && req.jobId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId required for jd_qa");
        }
        Boolean incResume = Boolean.TRUE.equals(req.includeResume());
        if (incResume) {
            if (principal == null || principal.role() != UserRole.CANDIDATE) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "resume_only_for_candidate");
            }
        }

        Long uid = principal != null ? principal.id() : null;
        String anonHash = null;
        if (uid == null) {
            String dev = req.deviceSessionId() != null ? req.deviceSessionId().trim() : "";
            if (dev.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deviceSessionId required");
            }
            anonHash = hashSession(dev);
        }

        AiConversation conv = resolveConversation(req, uid, anonHash, surface, req.jobId());
        List<AiMessage> prior = messageRepository.findByConversation_IdOrderByIdAsc(conv.getId());

        String userContent =
                prior.isEmpty()
                        ? buildFirstUserPayload(req, principal, conv.getJob(), incResume) + "\n\n用户说：\n" + msg
                        : msg;

        AiMessage um = new AiMessage();
        um.setConversation(conv);
        um.setRole("user");
        um.setContent(userContent);
        messageRepository.save(um);

        List<Map<String, String>> llmMessages = buildLlmMessages(conv, surface, prior, userContent);
        String out = pythonLlmClient.complete(llmMessages);

        AiMessage am = new AiMessage();
        am.setConversation(conv);
        am.setRole("assistant");
        am.setContent(out);
        messageRepository.save(am);

        conv.setUpdatedAt(Instant.now());
        conversationRepository.save(conv);

        String tenant = uid != null ? String.valueOf(uid) : "_anon";
        usageMeteringService.increment(tenant, "ai_chat_turns", 1);
        auditService.record(
                tenant,
                principal != null ? principal.email() : "anon:" + rateKey,
                "AI_CHAT_TURN",
                "conversation",
                conv.getPublicId().toString(),
                Map.of("surface", surface, "job_id", req.jobId() != null ? req.jobId() : ""));

        return new ChatTurnResponse(out, conv.getPublicId().toString());
    }

    /**
     * 流式一轮：在调用线程中落库用户消息并构造 LLM messages（须处于事务中由调用方通过代理触发）。
     */
    @Transactional
    public StreamTurnPrep prepareStreamTurn(ChatTurnRequest req, UserPrincipal principal, String rateKey) {
        String msg = req.message() != null ? req.message().trim() : "";
        if (msg.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message required");
        }
        if (msg.length() > userMessageMaxChars) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "message too long");
        }
        String surface = req.surface() != null ? req.surface().trim() : "";
        if (!surface.equals("sidebar") && !surface.equals("jd_qa") && !surface.equals("resume")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid surface");
        }
        if ("jd_qa".equals(surface) && req.jobId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "jobId required for jd_qa");
        }
        Boolean incResume = Boolean.TRUE.equals(req.includeResume());
        if (incResume) {
            if (principal == null || principal.role() != UserRole.CANDIDATE) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "resume_only_for_candidate");
            }
        }

        Long uid = principal != null ? principal.id() : null;
        String anonHash = null;
        if (uid == null) {
            String dev = req.deviceSessionId() != null ? req.deviceSessionId().trim() : "";
            if (dev.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "deviceSessionId required");
            }
            anonHash = hashSession(dev);
        }

        AiConversation conv = resolveConversation(req, uid, anonHash, surface, req.jobId());
        List<AiMessage> prior = messageRepository.findByConversation_IdOrderByIdAsc(conv.getId());

        String userContent =
                prior.isEmpty()
                        ? buildFirstUserPayload(req, principal, conv.getJob(), incResume) + "\n\n用户说：\n" + msg
                        : msg;

        AiMessage um = new AiMessage();
        um.setConversation(conv);
        um.setRole("user");
        um.setContent(userContent);
        messageRepository.save(um);

        List<Map<String, String>> llmMessages = buildLlmMessages(conv, surface, prior, userContent);
        return new StreamTurnPrep(conv.getId(), conv.getPublicId(), llmMessages);
    }

    public void runStreamRound(
            StreamTurnPrep prep,
            UserPrincipal principal,
            String rateKey,
            ChatTurnRequest req,
            SseEmitter emitter) {
        try {
            emitter.send(
                    SseEmitter.event()
                            .name("meta")
                            .data(
                                    Map.of("conversationId", prep.publicConvId().toString()),
                                    MediaType.APPLICATION_JSON));
            StringBuilder acc = new StringBuilder();
            pythonLlmClient.streamComplete(
                    prep.llmMessages(),
                    chunk -> {
                        acc.append(chunk);
                        try {
                            emitter.send(
                                    SseEmitter.event()
                                            .name("delta")
                                            .data(Map.of("t", chunk), MediaType.APPLICATION_JSON));
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    });
            finalizeStreamTurn(prep, acc.toString(), principal, rateKey, req);
            emitter.complete();
        } catch (Exception e) {
            emitter.completeWithError(e);
        }
    }

    public void finalizeStreamTurn(
            StreamTurnPrep prep,
            String out,
            UserPrincipal principal,
            String rateKey,
            ChatTurnRequest req) {
        transactionTemplate.executeWithoutResult(
                status -> {
                    AiConversation conv =
                            conversationRepository
                                    .findById(prep.conversationDbId())
                                    .orElseThrow(
                                            () ->
                                                    new ResponseStatusException(
                                                            HttpStatus.NOT_FOUND, "conversation missing"));
                    AiMessage am = new AiMessage();
                    am.setConversation(conv);
                    am.setRole("assistant");
                    am.setContent(out);
                    messageRepository.save(am);
                    conv.setUpdatedAt(Instant.now());
                    conversationRepository.save(conv);
                });
        Long uid = principal != null ? principal.id() : null;
        String surface = req.surface() != null ? req.surface().trim() : "";
        String tenant = uid != null ? String.valueOf(uid) : "_anon";
        usageMeteringService.increment(tenant, "ai_chat_turns", 1);
        auditService.record(
                tenant,
                principal != null ? principal.email() : "anon:" + rateKey,
                "AI_CHAT_TURN_STREAM",
                "conversation",
                prep.publicConvId().toString(),
                Map.of("surface", surface, "job_id", req.jobId() != null ? req.jobId() : ""));
    }

    private List<Map<String, String>> buildLlmMessages(
            AiConversation conv, String surface, List<AiMessage> prior, String latestUserContent) {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(Map.of("role", "system", "content", AiChatPrompts.systemForSurface(surface)));

        int capPairs = Math.max(1, maxLlmMessages / 2);
        List<AiMessage> tail = prior;
        if (prior.size() > capPairs * 2) {
            tail = prior.subList(prior.size() - capPairs * 2, prior.size());
        }
        for (AiMessage m : tail) {
            list.add(Map.of("role", m.getRole(), "content", m.getContent()));
        }
        list.add(Map.of("role", "user", "content", latestUserContent));

        if (list.size() > maxLlmMessages + 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "conversation too long");
        }
        return list;
    }

    private AiConversation resolveConversation(
            ChatTurnRequest req, Long uid, String anonHash, String surface, Long jobId) {
        UUID existingId = null;
        if (req.conversationId() != null && !req.conversationId().isBlank()) {
            try {
                existingId = UUID.fromString(req.conversationId().trim());
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid conversationId");
            }
        }

        Job jobEntity = null;
        if (jobId != null) {
            jobEntity =
                    jobRepository
                            .findById(jobId)
                            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "job not found"));
        }

        if (existingId == null) {
            return createConversation(uid, anonHash, surface, jobEntity);
        }

        AiConversation c =
                conversationRepository
                        .findByPublicId(existingId)
                        .orElseThrow(
                                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "conversation not found"));

        if (uid != null) {
            if (c.getUser() == null || !c.getUser().getId().equals(uid)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "conversation mismatch");
            }
        } else {
            if (!anonHash.equals(c.getAnonymousSessionHash())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "conversation mismatch");
            }
        }
        if (!surface.equals(c.getSurface())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "surface mismatch");
        }
        if (!sameJob(c.getJob(), jobEntity)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "job mismatch");
        }
        return c;
    }

    private static boolean sameJob(Job a, Job b) {
        if (a == null && b == null) {
            return true;
        }
        if (a == null || b == null) {
            return false;
        }
        return a.getId().equals(b.getId());
    }

    private AiConversation createConversation(Long uid, String anonHash, String surface, Job job) {
        AiConversation c = new AiConversation();
        c.setPublicId(UUID.randomUUID());
        c.setSurface(surface);
        if (uid != null) {
            c.setUser(userRepository.getReferenceById(uid));
        } else {
            c.setAnonymousSessionHash(anonHash);
        }
        c.setJob(job);
        return conversationRepository.save(c);
    }

    private String buildFirstUserPayload(
            ChatTurnRequest req, UserPrincipal principal, Job job, boolean includeResume) {
        StringBuilder sb = new StringBuilder();
        sb.append("## PAGE_CONTEXT\n");
        sb.append(pageContextJson(req.pageContext(), principal, req.jobId())).append("\n\n");

        if (job != null) {
            sb.append("## JOB_PACKET\n");
            sb.append(formatJobPacket(job)).append("\n\n");
        } else {
            sb.append("## JOB_PACKET\n(null)\n\n");
        }

        sb.append("## RESUME_PACKET\n");
        if (includeResume && principal != null && principal.role() == UserRole.CANDIDATE) {
            String rt =
                    resumeRepository
                            .findByUser_Id(principal.id())
                            .map(Resume::getFullText)
                            .orElse("");
            if (rt == null || rt.isBlank()) {
                sb.append("(empty)");
            } else {
                sb.append(truncate(rt, resumeMaxChars));
            }
        } else {
            sb.append("(not provided)");
        }
        return sb.toString();
    }

    private String pageContextJson(Map<String, Object> pageContext, UserPrincipal principal, Long jobId) {
        Map<String, Object> m = new HashMap<>();
        m.put("job_id", jobId);
        if (pageContext != null) {
            m.putAll(pageContext);
        }
        if (principal != null) {
            m.put("auth", principal.role().name().toLowerCase());
            m.put("user_id", principal.id());
        } else {
            m.put("auth", "anonymous");
        }
        try {
            return objectMapper.writeValueAsString(m);
        } catch (JsonProcessingException e) {
            return m.toString();
        }
    }

    private String formatJobPacket(Job j) {
        String company =
                j.getCompanyDisplayName() != null && !j.getCompanyDisplayName().isBlank()
                        ? j.getCompanyDisplayName()
                        : (j.getCompany() != null ? j.getCompany().getName() : "");
        String desc = j.getDescription() != null ? j.getDescription() : "";
        desc = truncate(desc, DESC_MAX);
        StringBuilder sb = new StringBuilder();
        sb.append("id: ").append(j.getId()).append("\n");
        sb.append("title: ").append(j.getTitle()).append("\n");
        sb.append("company: ").append(company).append("\n");
        sb.append("industry: ").append(nullToEmpty(j.getIndustry())).append("\n");
        sb.append("industry_macro: ").append(nullToEmpty(j.getIndustryMacro())).append("\n");
        sb.append("location: ").append(nullToEmpty(j.getLocation())).append("\n");
        sb.append("job_type: ").append(nullToEmpty(j.getJobType())).append("\n");
        if (j.getSalaryMin() != null || j.getSalaryMax() != null) {
            sb.append("salary: ")
                    .append(Optional.ofNullable(j.getSalaryMin()).orElse(0))
                    .append(" - ")
                    .append(Optional.ofNullable(j.getSalaryMax()).orElse(0))
                    .append("\n");
        }
        sb.append("description:\n").append(desc);
        return sb.toString();
    }

    private static String nullToEmpty(String s) {
        return s != null ? s : "";
    }

    private static String truncate(String s, int max) {
        if (s.length() <= max) {
            return s;
        }
        return s.substring(0, max) + "\n…(truncated)";
    }

    private String hashSession(String deviceSessionId) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String raw = deviceSessionId + "\n" + sessionPepper;
            byte[] d = md.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(d.length * 2);
            for (byte b : d) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
