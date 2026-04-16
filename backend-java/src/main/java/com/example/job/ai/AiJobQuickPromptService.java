package com.example.job.ai;

import com.example.job.job.Job;
import com.example.job.resume.Resume;
import com.example.job.resume.ResumeRepository;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;

@Service
public class AiJobQuickPromptService {

    private final ResumeRepository resumeRepository;

    public AiJobQuickPromptService(ResumeRepository resumeRepository) {
        this.resumeRepository = resumeRepository;
    }

    public List<Map<String, String>> buildMessages(
            String kind, Job job, UserPrincipal principal) {
        return switch (kind) {
            case "jd_summary" -> jdSummaryMessages(job);
            case "interview" -> interviewMessages(job);
            case "resume_tips" -> resumeTipsMessages(job, principal);
            default ->
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST, "invalid kind: " + kind);
        };
    }

    private static List<Map<String, String>> jdSummaryMessages(Job job) {
        String sys =
                "你是招聘顾问。用简洁中文分点总结职位：核心职责、硬性要求、加分项、薪资福利线索、潜在风险（如有）。不要编造未在 JD 中出现的信息。";
        String user =
                "职位标题：\n"
                        + job.getTitle()
                        + "\n\n职位描述：\n"
                        + (job.getDescription() != null ? job.getDescription() : "");
        return List.of(Map.of("role", "system", "content", sys), Map.of("role", "user", "content", user));
    }

    private static List<Map<String, String>> interviewMessages(Job job) {
        String sys = "你是技术面试官。根据职位信息列出 6～8 个面试问题，并每题一行说明考察点。使用中文。";
        String user =
                "职位："
                        + job.getTitle()
                        + "\n描述：\n"
                        + (job.getDescription() != null ? job.getDescription() : "");
        return List.of(Map.of("role", "system", "content", sys), Map.of("role", "user", "content", user));
    }

    private List<Map<String, String>> resumeTipsMessages(Job job, UserPrincipal principal) {
        if (principal == null || principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        String resumeText =
                resumeRepository
                        .findByUser_Id(principal.id())
                        .map(Resume::getFullText)
                        .orElse("");
        if (resumeText.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "resume_empty");
        }
        String sys =
                "你是职业顾问。根据目标职位 JD，对候选人简历给出可执行的修改建议（条列），不要直接替候选人编造经历。";
        String user =
                "JD 标题："
                        + job.getTitle()
                        + "\nJD：\n"
                        + job.getDescription()
                        + "\n\n简历：\n"
                        + resumeText;
        return List.of(Map.of("role", "system", "content", sys), Map.of("role", "user", "content", user));
    }
}
