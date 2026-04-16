package com.example.job.recommendation;

import com.example.job.resume.Resume;
import com.example.job.resume.ResumeRepository;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Component
public class CandidateRecommendTextBuilder {

    private final ResumeRepository resumeRepository;
    private final CandidateProfileRepository candidateProfileRepository;

    public CandidateRecommendTextBuilder(
            ResumeRepository resumeRepository, CandidateProfileRepository candidateProfileRepository) {
        this.resumeRepository = resumeRepository;
        this.candidateProfileRepository = candidateProfileRepository;
    }

    /** 拼接求职期望与简历全文，供向量推荐单字段使用；均可为空时返回空白。 */
    public String buildForUser(Long userId) {
        List<String> parts = new ArrayList<>();

        Optional<CandidateProfile> profOpt = candidateProfileRepository.findById(userId);
        profOpt.ifPresent(p -> {
            List<String> lines = new ArrayList<>();
            if (notBlank(p.getExpectedCity())) {
                lines.add("期望城市：" + p.getExpectedCity().trim());
            }
            if (notBlank(p.getExpectedIndustry())) {
                lines.add("期望行业：" + p.getExpectedIndustry().trim());
            }
            if (notBlank(p.getYearsExperience())) {
                lines.add("工作年限：" + p.getYearsExperience().trim());
            }
            if (p.getExpectedSalaryMin() != null || p.getExpectedSalaryMax() != null) {
                String a = p.getExpectedSalaryMin() != null ? p.getExpectedSalaryMin() + "元/月" : "";
                String b = p.getExpectedSalaryMax() != null ? p.getExpectedSalaryMax() + "元/月" : "";
                if (!a.isEmpty() && !b.isEmpty()) {
                    lines.add("期望月薪：" + a + "～" + b);
                } else if (!a.isEmpty()) {
                    lines.add("期望月薪：不低于" + a);
                } else {
                    lines.add("期望月薪：不高于" + b);
                }
            }
            if (!lines.isEmpty()) {
                parts.add("【求职期望】\n" + String.join("\n", lines));
            }
        });

        resumeRepository
                .findByUser_Id(userId)
                .map(Resume::getFullText)
                .filter(this::notBlank)
                .ifPresent(text -> parts.add("【简历正文】\n" + text.trim()));

        return String.join("\n\n", parts).trim();
    }

    private boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
