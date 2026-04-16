package com.example.job.job;

import com.example.job.ai.PythonLlmClient;
import com.example.job.recommendation.RecommendationRefreshService;
import com.example.job.common.util.AfterCommit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

/**
 * 发布职位后异步调用 LLM 生成 {@link Job#getMatchingSummary()}，供雇主候选人向量匹配聚焦能力与技术栈。
 */
@Service
public class JobMatchingSummaryService {

    private static final Logger log = LoggerFactory.getLogger(JobMatchingSummaryService.class);

    private final JobRepository jobRepository;
    private final PythonLlmClient pythonLlmClient;
    private final TransactionTemplate transactionTemplate;
    private final RecommendationRefreshService recommendationRefreshService;

    public JobMatchingSummaryService(
            JobRepository jobRepository,
            PythonLlmClient pythonLlmClient,
            TransactionTemplate transactionTemplate,
            RecommendationRefreshService recommendationRefreshService) {
        this.jobRepository = jobRepository;
        this.pythonLlmClient = pythonLlmClient;
        this.transactionTemplate = transactionTemplate;
        this.recommendationRefreshService = recommendationRefreshService;
    }

    /**
     * 由 {@link JobService} 在 {@link com.example.job.common.util.AfterCommit} 中调用；内部再跑独立事务，失败仅打日志。
     */
    public void scheduleRefreshForJob(Long jobId) {
        transactionTemplate.executeWithoutResult(status -> {
            try {
                refreshInternal(jobId);
            } catch (Exception e) {
                log.warn("matching_summary generation failed for job {}", jobId, e);
            }
        });
    }

    private void refreshInternal(Long jobId) {
        Job j = jobRepository.findById(jobId).orElse(null);
        if (j == null || j.getStatus() != JobStatus.PUBLISHED) {
            return;
        }
        String title = j.getTitle() != null ? j.getTitle() : "";
        String desc = j.getDescription() != null ? j.getDescription() : "";
        if (title.isBlank() && desc.isBlank()) {
            return;
        }
        List<Map<String, String>> messages =
                List.of(
                        Map.of(
                                "role",
                                "system",
                                "content",
                                "你是招聘与人才匹配助手。请用中文输出一段不超过 600 字的职位匹配摘要，突出：岗位核心职责、技术栈与工具、硬性条件（学历/年限/地点/证书等）。"
                                        + "严格依据下方职位信息，不要编造未出现的内容。不要寒暄。"),
                        Map.of("role", "user", "content", "职位标题：\n" + title + "\n\n职位描述：\n" + desc));
        String out = pythonLlmClient.complete(messages);
        if (out == null || out.isBlank()) {
            return;
        }
        String trimmed = out.trim();
        if (trimmed.length() > 8000) {
            trimmed = trimmed.substring(0, 8000);
        }
        j.setMatchingSummary(trimmed);
        jobRepository.save(j);
        AfterCommit.runAsync(() -> recommendationRefreshService.recomputeForJob(jobId));
    }
}
