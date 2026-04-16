package com.example.job.recommendation;

import com.example.job.embedding.JobEmbeddingService;

import com.example.job.job.JobRepository;
import com.example.job.job.JobStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.Executor;

/**
 * 对库中缺失 {@code embedding_vector} 的职位与候选人档案调用 Python embed 回填（与线上一致逻辑）。
 */
@Service
public class EmbeddingBackfillService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingBackfillService.class);

    private final JobRepository jobRepository;
    private final CandidateProfileRepository candidateProfileRepository;
    private final JobEmbeddingService jobEmbeddingService;
    private final CandidateEmbeddingService candidateEmbeddingService;
    private final Executor recommendationRebuildExecutor;

    public EmbeddingBackfillService(
            JobRepository jobRepository,
            CandidateProfileRepository candidateProfileRepository,
            JobEmbeddingService jobEmbeddingService,
            CandidateEmbeddingService candidateEmbeddingService,
            @Qualifier("recommendationRebuildExecutor") Executor recommendationRebuildExecutor) {
        this.jobRepository = jobRepository;
        this.candidateProfileRepository = candidateProfileRepository;
        this.jobEmbeddingService = jobEmbeddingService;
        this.candidateEmbeddingService = candidateEmbeddingService;
        this.recommendationRebuildExecutor = recommendationRebuildExecutor;
    }

    /**
     * @param includeDraftJobs true 时包含非 PUBLISHED 职位；false 时仅已发布且缺向量的岗位（默认招聘场景）
     */
    public BackfillSnapshot snapshotMissing(boolean includeDraftJobs) {
        List<Long> jobIds =
                includeDraftJobs
                        ? jobRepository.findIdsMissingEmbeddingAnyStatus()
                        : jobRepository.findIdsByStatusMissingEmbedding(JobStatus.PUBLISHED);
        List<Long> userIds = candidateProfileRepository.findUserIdsMissingEmbedding();
        return new BackfillSnapshot(jobIds, userIds);
    }

    /** 异步执行回填（与全量推荐重建共用线程池，避免阻塞 HTTP）。 */
    public void scheduleBackfillMissingEmbeddings(boolean includeDraftJobs) {
        recommendationRebuildExecutor.execute(() -> runBackfillMissingEmbeddings(includeDraftJobs));
    }

    public void runBackfillMissingEmbeddings(boolean includeDraftJobs) {
        List<Long> jobIds =
                includeDraftJobs
                        ? jobRepository.findIdsMissingEmbeddingAnyStatus()
                        : jobRepository.findIdsByStatusMissingEmbedding(JobStatus.PUBLISHED);
        List<Long> userIds = candidateProfileRepository.findUserIdsMissingEmbedding();

        int jobOk = 0;
        int jobFail = 0;
        for (Long id : jobIds) {
            try {
                jobEmbeddingService.embedAndSave(id);
                jobOk++;
            } catch (Exception e) {
                jobFail++;
                log.warn("backfill job embedding failed jobId={}", id, e);
            }
        }

        int candOk = 0;
        int candFail = 0;
        for (Long uid : userIds) {
            try {
                candidateEmbeddingService.embedAndSave(uid);
                candOk++;
            } catch (Exception e) {
                candFail++;
                log.warn("backfill candidate embedding failed userId={}", uid, e);
            }
        }

        log.info(
                "embedding backfill finished: jobs ok={} fail={} (total {}); candidates ok={} fail={} (total {});"
                        + " includeDraftJobs={}",
                jobOk,
                jobFail,
                jobIds.size(),
                candOk,
                candFail,
                userIds.size(),
                includeDraftJobs);
    }

    public record BackfillSnapshot(List<Long> jobIds, List<Long> candidateUserIds) {
        public int jobCount() {
            return jobIds != null ? jobIds.size() : 0;
        }

        public int candidateCount() {
            return candidateUserIds != null ? candidateUserIds.size() : 0;
        }
    }
}
