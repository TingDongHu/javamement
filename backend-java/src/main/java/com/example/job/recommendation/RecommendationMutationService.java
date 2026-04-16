package com.example.job.recommendation;

import com.example.job.embedding.JobEmbeddingService;

import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.job.JobSimilarJob;
import com.example.job.job.JobSimilarJobRepository;
import com.example.job.job.JobStatus;
import com.example.job.resume.Resume;
import com.example.job.resume.ResumeRepository;
import com.example.job.embedding.JobEmbeddingMatrix;
import com.example.job.embedding.JobEmbeddingMatrixBuilder;
import com.example.job.embedding.JobEmbeddingVectorParser;
import com.example.job.embedding.JobGlobalSimilarity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;

@Service
public class RecommendationMutationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationMutationService.class);

    private final JobRepository jobRepository;
    private final ResumeRepository resumeRepository;
    private final JobSimilarJobRepository jobSimilarJobRepository;
    private final CandidateJobRecommendationRepository candidateJobRecommendationRepository;
    private final RecommendationRebuildRunRepository rebuildRunRepository;
    private final RecommendationService recommendationService;
    private final CandidateRecommendTextBuilder candidateRecommendTextBuilder;
    private final CandidateProfileRepository candidateProfileRepository;
    private final JobEmbeddingMatrixBuilder jobEmbeddingMatrixBuilder;
    private final JobEmbeddingVectorParser jobEmbeddingVectorParser;
    private final EmployerJobCandidateRecommendationRepository employerJobCandidateRecommendationRepository;
    private final EmployerCandidateRecommendationService employerCandidateRecommendationService;
    private final CandidateEmbeddingService candidateEmbeddingService;
    private final JobEmbeddingService jobEmbeddingService;
    private final Executor recommendationRebuildExecutor;

    /** 自引用代理，用于 REQUIRES_NEW 短事务（避免全量相似长事务占用连接导致后续批次失败）。 */
    private final RecommendationMutationService self;

    /**
     * 候选人 recommend / recomputeForUser 等：每次请求最多带入多少条在招职位作为向量匹配池（与相似全量「遍历多少职位」无关）。
     */
    @Value("${app.recommend.max-jobs:500}")
    private int maxJobs;

    /**
     * 全量相似（基于 embedding 向量）：每积累多少条 source 的边后做一次 {@code REQUIRES_NEW} 落库，避免长事务与单条过大。
     */
    @Value("${app.recommend.similar-rebuild-chunk-size:200}")
    private int similarRebuildChunkSize;

    @Value("${app.recommend.similar-top-k:8}")
    private int similarTopK;

    @Value("${app.recommend.candidate-top-k:10}")
    private int candidateTopK;

    public RecommendationMutationService(
            JobRepository jobRepository,
            ResumeRepository resumeRepository,
            JobSimilarJobRepository jobSimilarJobRepository,
            CandidateJobRecommendationRepository candidateJobRecommendationRepository,
            RecommendationRebuildRunRepository rebuildRunRepository,
            RecommendationService recommendationService,
            CandidateRecommendTextBuilder candidateRecommendTextBuilder,
            CandidateProfileRepository candidateProfileRepository,
            JobEmbeddingMatrixBuilder jobEmbeddingMatrixBuilder,
            JobEmbeddingVectorParser jobEmbeddingVectorParser,
            EmployerJobCandidateRecommendationRepository employerJobCandidateRecommendationRepository,
            EmployerCandidateRecommendationService employerCandidateRecommendationService,
            CandidateEmbeddingService candidateEmbeddingService,
            JobEmbeddingService jobEmbeddingService,
            @Qualifier("recommendationRebuildExecutor") Executor recommendationRebuildExecutor,
            @Lazy RecommendationMutationService self) {
        this.jobRepository = jobRepository;
        this.resumeRepository = resumeRepository;
        this.jobSimilarJobRepository = jobSimilarJobRepository;
        this.candidateJobRecommendationRepository = candidateJobRecommendationRepository;
        this.rebuildRunRepository = rebuildRunRepository;
        this.recommendationService = recommendationService;
        this.candidateRecommendTextBuilder = candidateRecommendTextBuilder;
        this.candidateProfileRepository = candidateProfileRepository;
        this.jobEmbeddingMatrixBuilder = jobEmbeddingMatrixBuilder;
        this.jobEmbeddingVectorParser = jobEmbeddingVectorParser;
        this.employerJobCandidateRecommendationRepository = employerJobCandidateRecommendationRepository;
        this.employerCandidateRecommendationService = employerCandidateRecommendationService;
        this.candidateEmbeddingService = candidateEmbeddingService;
        this.jobEmbeddingService = jobEmbeddingService;
        this.recommendationRebuildExecutor = recommendationRebuildExecutor;
        this.self = self;
    }

    @Transactional
    public void clearCaches(RecommendationRebuildScope scope) {
        switch (scope) {
            case BOTH -> {
                jobSimilarJobRepository.deleteAllRows();
                candidateJobRecommendationRepository.deleteAllRows();
            }
            case SIMILAR -> jobSimilarJobRepository.deleteAllRows();
            case CANDIDATE -> candidateJobRecommendationRepository.deleteAllRows();
            case EMPLOYER -> employerJobCandidateRecommendationRepository.deleteAllRows();
        }
        jobSimilarJobRepository.flush();
        candidateJobRecommendationRepository.flush();
        employerJobCandidateRecommendationRepository.flush();
    }

    /**
     * 全量重建：删除与多批写库不得放在同一长事务中，否则易长时间占用 DB 连接，后续批次失败。
     */
    public void performFullRebuild(long runId, RecommendationRebuildScope scope) {
        self.deleteCachesForRebuild(scope);

        if (scope == RecommendationRebuildScope.EMPLOYER) {
            int employerRows = performFullEmployerCandidateRebuild();
            self.finishRunEmployerSuccess(runId, employerRows);
            return;
        }

        int similarCount = 0;
        if (scope == RecommendationRebuildScope.BOTH || scope == RecommendationRebuildScope.SIMILAR) {
            similarCount = performFullJobSimilarRebuild();
        }

        int candRows = 0;
        if (scope == RecommendationRebuildScope.BOTH || scope == RecommendationRebuildScope.CANDIDATE) {
            candRows = performFullCandidateRebuild();
        }

        self.finishRunSuccess(runId, similarCount, candRows);
    }

    @Transactional
    public void deleteCachesForRebuild(RecommendationRebuildScope scope) {
        switch (scope) {
            case BOTH -> {
                jobSimilarJobRepository.deleteAllRows();
                candidateJobRecommendationRepository.deleteAllRows();
            }
            case SIMILAR -> jobSimilarJobRepository.deleteAllRows();
            case CANDIDATE -> candidateJobRecommendationRepository.deleteAllRows();
        }
        jobSimilarJobRepository.flush();
        candidateJobRecommendationRepository.flush();
    }

    @Transactional
    public void finishRunSuccess(long runId, int jobSim, int cand) {
        finishRun(runId, "DONE", null, jobSim, cand);
    }

    @Transactional
    public void finishRunEmployerSuccess(long runId, int employerRows) {
        rebuildRunRepository
                .findById(runId)
                .ifPresent(
                        r -> {
                            r.setFinishedAt(Instant.now());
                            r.setStatus("DONE");
                            r.setMessage("employer_job_candidate_rows=" + employerRows);
                            r.setJobSimilarRows(0);
                            r.setCandidateRecRows(employerRows);
                            rebuildRunRepository.save(r);
                        });
    }

    /** 每批相似边单独提交，避免长事务。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistJobSimilarChunk(List<JobSimilarJob> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        jobSimilarJobRepository.saveAll(rows);
    }

    /** 全量候选人推荐时每个用户单独事务，避免整段全量在一个事务里。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int replaceCandidateRowsTx(Long userId, Map<String, Object> recommendResult) {
        return replaceCandidateRows(userId, recommendResult);
    }

    /**
     * 全量写入 {@code job_similar_job}：读取已发布职位的 {@code embedding_vector}，在**全库**有向量的职位间算余弦
     * Top-K，再按 {@link #similarRebuildChunkSize} 分批 {@code REQUIRES_NEW} 落库。不调用 Python。
     */
    private int performFullJobSimilarRebuild() {
        int persistEvery = similarRebuildChunkSize;
        if (persistEvery < 1) {
            persistEvery = 200;
        }
        long publishedTotal = jobRepository.countByStatus(JobStatus.PUBLISHED);
        List<Job> published = jobRepository.findAllByStatusOrderById(JobStatus.PUBLISHED);
        Optional<JobEmbeddingMatrix> matrixOpt = jobEmbeddingMatrixBuilder.build(published);
        if (matrixOpt.isEmpty()) {
            log.warn(
                    "Full job-similar rebuild skipped: need at least 2 PUBLISHED jobs with valid embedding_vector "
                            + "(published_total={}); run algorithm-python/backfill_job_embeddings.py first",
                    publishedTotal);
            return 0;
        }
        JobEmbeddingMatrix matrix = matrixOpt.get();
        long[] ids = matrix.jobIds();
        double[][] rows = matrix.normalizedRows();
        int n = ids.length;
        int topK = similarTopK;
        log.info(
                "Full job-similar rebuild (embedding): {} jobs in matrix (published_total={}), "
                        + "persist every {} sources",
                n,
                publishedTotal,
                persistEvery);
        List<JobSimilarJob> buffer = new ArrayList<>();
        int totalRows = 0;
        int sourcesInBatch = 0;
        for (int i = 0; i < n; i++) {
            List<JobGlobalSimilarity.ScoredTarget> targets =
                    JobGlobalSimilarity.topKCosine(rows, ids, i, topK);
            int rank = 1;
            for (JobGlobalSimilarity.ScoredTarget t : targets) {
                JobSimilarJob row = new JobSimilarJob();
                row.setSourceJobId(ids[i]);
                row.setTargetJobId(t.targetJobId());
                row.setScore(t.score());
                row.setRank(rank++);
                row.setUpdatedAt(Instant.now());
                buffer.add(row);
            }
            sourcesInBatch++;
            if (sourcesInBatch >= persistEvery || i == n - 1) {
                self.persistJobSimilarChunk(buffer);
                totalRows += buffer.size();
                buffer.clear();
                sourcesInBatch = 0;
            }
        }
        long distinctSourceIds = jobSimilarJobRepository.countDistinctSourceJobId();
        log.info(
                "Full job-similar rebuild finished: total_edge_rows={}, distinct_source_job_id={} (from DB)",
                totalRows,
                distinctSourceIds);
        return totalRows;
    }

    /** 全量写入 {@code employer_job_candidate_recommendation}（每条已发布职位调 Python candidates-for-job）。 */
    private int performFullEmployerCandidateRebuild() {
        List<Job> published = jobRepository.findAllByStatusOrderById(JobStatus.PUBLISHED);
        int sum = 0;
        for (Job j : published) {
            if (j.getCompany() == null) {
                continue;
            }
            try {
                sum += employerCandidateRecommendationService.rebuildCacheForPublishedJobAdmin(j.getId());
            } catch (Exception e) {
                log.warn("Full employer candidate rebuild failed jobId={}", j.getId(), e);
            }
        }
        log.info("Full employer-job-candidate rebuild finished: sum_rank_rows={}", sum);
        return sum;
    }

    /** 全量写入 {@code candidate_job_recommendation}（有简历/资料文本的用户调 Python recommend）。 */
    private int performFullCandidateRebuild() {
        int candRows = 0;
        List<Resume> resumes = resumeRepository.findAllWithNonBlankFullText();
        Set<Long> seenUser = new HashSet<>();
        for (Resume resume : resumes) {
            Long uid = resume.getUser().getId();
            if (seenUser.contains(uid)) {
                continue;
            }
            String pack = candidateRecommendTextBuilder.buildForUser(uid);
            if (pack.isBlank()) {
                continue;
            }
            Map<String, Object> rec =
                    recommendationService.recommend(pack, candidateTopK, maxJobs);
            candRows += self.replaceCandidateRowsTx(uid, rec);
            seenUser.add(uid);
        }

        for (CandidateProfile p : candidateProfileRepository.findAll()) {
            Long uid = p.getUserId();
            if (seenUser.contains(uid)) {
                continue;
            }
            String pack = candidateRecommendTextBuilder.buildForUser(uid);
            if (pack.isBlank()) {
                continue;
            }
            Map<String, Object> rec =
                    recommendationService.recommend(pack, candidateTopK, maxJobs);
            candRows += self.replaceCandidateRowsTx(uid, rec);
            seenUser.add(uid);
        }
        return candRows;
    }

    private int replaceCandidateRows(Long userId, Map<String, Object> recommendResult) {
        candidateJobRecommendationRepository.deleteByUserId(userId);
        candidateJobRecommendationRepository.flush();
        Object jobsObj = recommendResult.get("jobs");
        if (!(jobsObj instanceof List<?> list) || list.isEmpty()) {
            return 0;
        }
        int rank = 1;
        List<CandidateJobRecommendation> rows = new ArrayList<>();
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) {
                continue;
            }
            Object jid = m.get("job_id");
            Object score = m.get("score");
            if (jid == null || score == null) {
                continue;
            }
            CandidateJobRecommendation r = new CandidateJobRecommendation();
            r.setUserId(userId);
            r.setJobId(((Number) jid).longValue());
            r.setScore(((Number) score).doubleValue());
            r.setRank(rank++);
            r.setUpdatedAt(Instant.now());
            rows.add(r);
        }
        candidateJobRecommendationRepository.saveAll(rows);
        return rows.size();
    }

    public void recomputeForUser(Long userId) {
        self.recomputeForUserTx(userId);
        try {
            candidateEmbeddingService.embedAndSave(userId);
        } catch (Exception e) {
            log.warn("candidate embedAndSave failed userId={}", userId, e);
        }
        recommendationRebuildExecutor.execute(
                () -> {
                    try {
                        employerCandidateRecommendationService.rebuildEmployerCachesForAllPublishedJobs();
                    } catch (Exception e) {
                        log.warn("rebuild employer caches after user update failed userId={}", userId, e);
                    }
                });
    }

    @Transactional
    public void recomputeForUserTx(Long userId) {
        String pack = candidateRecommendTextBuilder.buildForUser(userId);
        if (pack.isBlank()) {
            candidateJobRecommendationRepository.deleteByUserId(userId);
            return;
        }
        try {
            Map<String, Object> rec =
                    recommendationService.recommend(pack, candidateTopK, maxJobs);
            replaceCandidateRows(userId, rec);
        } catch (Exception e) {
            log.warn("recomputeForUser failed userId={}", userId, e);
        }
    }

    @Transactional
    public void recomputeForJob(Long jobId) {
        Job source = jobRepository.findById(jobId).orElse(null);
        if (source == null || source.getStatus() != JobStatus.PUBLISHED) {
            return;
        }
        try {
            try {
                jobEmbeddingService.embedAndSave(jobId);
            } catch (Exception e) {
                log.warn("recomputeForJob: job embed failed jobId={}", jobId, e);
            }
            source = jobRepository.findById(jobId).orElse(null);
            if (source == null) {
                return;
            }
            Optional<double[]> srcOpt =
                    jobEmbeddingVectorParser.parseAndNormalize(source.getEmbeddingVectorJson());
            if (srcOpt.isEmpty()) {
                log.warn(
                        "recomputeForJob: job {} has no valid embedding after embed, clearing similar rows",
                        jobId);
                jobSimilarJobRepository.deleteBySourceJobId(jobId);
                employerJobCandidateRecommendationRepository.deleteByJobId(jobId);
                return;
            }
            double[] src = srcOpt.get();
            List<Job> others =
                    jobRepository.findAllByStatusOrderById(JobStatus.PUBLISHED).stream()
                            .filter(j -> !j.getId().equals(jobId))
                            .toList();
            List<JobGlobalSimilarity.ScoredTarget> scored = new ArrayList<>();
            for (Job j : others) {
                Optional<double[]> vo =
                        jobEmbeddingVectorParser.parseAndNormalize(j.getEmbeddingVectorJson());
                if (vo.isEmpty()) {
                    continue;
                }
                if (vo.get().length != src.length) {
                    continue;
                }
                double s = JobGlobalSimilarity.dot(src, vo.get());
                scored.add(new JobGlobalSimilarity.ScoredTarget(j.getId(), s));
            }
            scored.sort(
                    Comparator.comparingDouble(JobGlobalSimilarity.ScoredTarget::score)
                            .reversed());
            jobSimilarJobRepository.deleteBySourceJobId(jobId);
            jobSimilarJobRepository.flush();
            int rank = 1;
            List<JobSimilarJob> rows = new ArrayList<>();
            int cap = Math.min(similarTopK, scored.size());
            for (int i = 0; i < cap; i++) {
                JobGlobalSimilarity.ScoredTarget t = scored.get(i);
                JobSimilarJob e = new JobSimilarJob();
                e.setSourceJobId(jobId);
                e.setTargetJobId(t.targetJobId());
                e.setScore(t.score());
                e.setRank(rank++);
                e.setUpdatedAt(Instant.now());
                rows.add(e);
            }
            jobSimilarJobRepository.saveAll(rows);
            try {
                employerCandidateRecommendationService.rebuildCacheFromEmbeddings(jobId);
            } catch (Exception e) {
                log.warn("recomputeForJob: employer candidate cache failed jobId={}", jobId, e);
            }
        } catch (Exception e) {
            log.error("recomputeForJob failed jobId={}", jobId, e);
        }
    }

    private void finishRun(long runId, String status, String message, int jobSim, int cand) {
        rebuildRunRepository
                .findById(runId)
                .ifPresent(
                        r -> {
                            r.setFinishedAt(Instant.now());
                            r.setStatus(status);
                            r.setMessage(message);
                            r.setJobSimilarRows(jobSim);
                            r.setCandidateRecRows(cand);
                            rebuildRunRepository.save(r);
                        });
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markRunFailed(long runId, String message) {
        finishRun(runId, "FAILED", message, 0, 0);
    }

    public RecommendationRebuildRun getRun(long id) {
        return rebuildRunRepository
                .findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "run_not_found"));
    }

    public RecommendationRebuildRun getLatestRun() {
        return rebuildRunRepository
                .findFirstByOrderByIdDesc()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no_runs"));
    }
}
