package com.example.job.recommendation;

import com.example.job.embedding.JobEmbeddingService;

import com.example.job.company.Company;
import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.job.JobStatus;
import com.example.job.resume.ResumeRepository;
import com.example.job.company.CompanyRepository;
import com.example.job.dto.RecommendCandidateCardDto;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.embedding.JobEmbeddingVectorParser;
import com.example.job.embedding.JobGlobalSimilarity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@Service
public class EmployerCandidateRecommendationService {

    private static final Logger log = LoggerFactory.getLogger(EmployerCandidateRecommendationService.class);

    private final JobRepository jobRepository;
    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;
    private final CandidateProfileRepository candidateProfileRepository;
    private final EmployerJobCandidateRecommendationRepository employerJobCacheRepository;
    private final JobEmbeddingVectorParser jobEmbeddingVectorParser;
    private final JobEmbeddingService jobEmbeddingService;
    private final RecommendationService recommendationService;
    private final CandidateEmbeddingService candidateEmbeddingService;
    private final ResumeRepository resumeRepository;

    private final EmployerCandidateRecommendationService self;

    @Value("${app.recommend.employer-candidate-cache-ranks:50}")
    private int employerCandidateCacheRanks;

    /** 雇主端「加载推荐」时，最多为多少名「有简历但缺向量」的候选人补嵌（防单次请求过久）。 */
    @Value("${app.recommend.employer-candidate-embed-recovery-max:50}")
    private int employerCandidateEmbedRecoveryMax;

    public EmployerCandidateRecommendationService(
            JobRepository jobRepository,
            CompanyRepository companyRepository,
            UserRepository userRepository,
            CandidateProfileRepository candidateProfileRepository,
            EmployerJobCandidateRecommendationRepository employerJobCacheRepository,
            JobEmbeddingVectorParser jobEmbeddingVectorParser,
            JobEmbeddingService jobEmbeddingService,
            RecommendationService recommendationService,
            CandidateEmbeddingService candidateEmbeddingService,
            ResumeRepository resumeRepository,
            @Lazy EmployerCandidateRecommendationService self) {
        this.jobRepository = jobRepository;
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
        this.candidateProfileRepository = candidateProfileRepository;
        this.employerJobCacheRepository = employerJobCacheRepository;
        this.jobEmbeddingVectorParser = jobEmbeddingVectorParser;
        this.jobEmbeddingService = jobEmbeddingService;
        this.recommendationService = recommendationService;
        this.candidateEmbeddingService = candidateEmbeddingService;
        this.resumeRepository = resumeRepository;
        this.self = self;
    }

    @Transactional(readOnly = true)
    public List<RecommendCandidateCardDto> listForPublishedJob(Long jobId, UserPrincipal principal, int top) {
        Job j = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (j.getStatus() != JobStatus.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "job_not_published");
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "no_company"));
        if (j.getCompany() == null || !j.getCompany().getId().equals(c.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }

        int k = Math.min(Math.max(top, 1), 50);

        List<EmployerJobCandidateRecommendation> cached =
                employerJobCacheRepository.findByJobIdOrderByRankAsc(jobId, PageRequest.of(0, k));
        if (cached.isEmpty()) {
            try {
                self.rebuildCacheFromEmbeddings(jobId);
            } catch (Exception e) {
                log.warn("listForPublishedJob: on-demand employer cache rebuild failed jobId={}", jobId, e);
            }
            cached = self.findCachedForJob(jobId, k);
        }
        if (cached.isEmpty()) {
            Job fresh = jobRepository.findById(jobId).orElse(j);
            boolean jobMissingVec =
                    jobEmbeddingVectorParser.parseAndNormalize(fresh.getEmbeddingVectorJson()).isEmpty();
            long candidatesWithEmbedding = candidateProfileRepository.countByEmbeddingVectorJsonIsNotNull();
            boolean pythonReady = recommendationService.isPythonEmbeddingReady();
            if (!pythonReady) {
                log.warn(
                        "listForPublishedJob: empty recommendations; algorithm-python not READY at app.python.base-url"
                                + " (jobId={}, jobEmbeddingMissing={}, candidatesWithEmbedding={})",
                        jobId,
                        jobMissingVec,
                        candidatesWithEmbedding);
            } else if (jobMissingVec) {
                log.info(
                        "listForPublishedJob: empty cache and job missing embedding; Python READY — embed job then"
                                + " employer Top-K (jobId={})",
                        jobId);
                try {
                    self.embedJobOnly(jobId);
                    self.rebuildCacheFromEmbeddings(jobId);
                } catch (Exception e) {
                    log.warn("listForPublishedJob: embed+rebuild recovery failed jobId={}", jobId, e);
                }
                cached = self.findCachedForJob(jobId, k);
            } else {
                log.warn(
                        "listForPublishedJob: empty employer cache while job has embedding (jobId={},"
                                + " candidatesWithEmbedding={}); will try candidate embed recovery if Python READY",
                        jobId,
                        candidatesWithEmbedding);
            }
        }
        if (cached.isEmpty()) {
            Job j2 = jobRepository.findById(jobId).orElse(j);
            boolean jobHasVec = jobEmbeddingVectorParser.parseAndNormalize(j2.getEmbeddingVectorJson()).isPresent();
            if (jobHasVec && recommendationService.isPythonEmbeddingReady()) {
                log.info(
                        "listForPublishedJob: still empty; embedding up to {} resume holders missing vectors then"
                                + " Top-K (jobId={})",
                        employerCandidateEmbedRecoveryMax,
                        jobId);
                try {
                    self.embedCandidatesMissingEmbeddingLimited();
                    self.rebuildCacheFromEmbeddings(jobId);
                } catch (Exception e) {
                    log.warn("listForPublishedJob: candidate embed recovery failed jobId={}", jobId, e);
                }
                cached = self.findCachedForJob(jobId, k);
            }
        }
        return toDtosFromCache(cached);
    }

    /**
     * 为「有简历正文、候选人向量缺失」的用户调用 Python embed 写入档案（有上限），供雇主 Top-K 有候选可算。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void embedCandidatesMissingEmbeddingLimited() {
        int cap = Math.min(Math.max(employerCandidateEmbedRecoveryMax, 1), 200);
        var page = resumeRepository.findUserIdsWithResumeTextButMissingEmbedding(PageRequest.of(0, cap));
        for (Long uid : page.getContent()) {
            try {
                candidateEmbeddingService.embedAndSave(uid);
            } catch (Exception e) {
                log.warn("embedCandidatesMissingEmbeddingLimited: userId={}", uid, e);
            }
        }
    }

    /**
     * 单独提交职位嵌入，便于与后续 {@link #rebuildCacheFromEmbeddings} 分事务，保证 DB 中已落向量再算 Top-K。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void embedJobOnly(Long jobId) {
        jobEmbeddingService.embedAndSave(jobId);
    }

    /**
     * 独立只读事务查询缓存行，供「先重建再读」场景使用，避免与外层会话隔离导致读不到刚提交的数据。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<EmployerJobCandidateRecommendation> findCachedForJob(Long jobId, int limit) {
        int lim = Math.min(Math.max(limit, 1), 50);
        return employerJobCacheRepository.findByJobIdOrderByRankAsc(jobId, PageRequest.of(0, lim));
    }

    /**
     * 基于 jobs / candidate_profiles 中已存向量在 Java 内算 Top-K，写入 {@code employer_job_candidate_recommendation}。
     *
     * @return 写入行数
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int rebuildCacheFromEmbeddings(Long jobId) {
        Job job = jobRepository.findById(jobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.PUBLISHED || job.getCompany() == null) {
            return 0;
        }
        Optional<double[]> jobVecOpt = jobEmbeddingVectorParser.parseAndNormalize(job.getEmbeddingVectorJson());
        if (jobVecOpt.isEmpty()) {
            employerJobCacheRepository.deleteByJobId(jobId);
            log.warn("rebuildCacheFromEmbeddings: job {} has no embedding_vector, cleared employer cache", jobId);
            return 0;
        }
        double[] jobVec = jobVecOpt.get();
        int dim = jobVec.length;

        int maxRows = Math.min(Math.max(employerCandidateCacheRanks, 1), 100);
        List<HybridRow> acc = new ArrayList<>();
        int pageIdx = 0;
        final int pageSize = 200;
        while (true) {
            Pageable pg = PageRequest.of(pageIdx++, pageSize);
            Page<CandidateProfile> page = candidateProfileRepository.findByEmbeddingVectorJsonIsNotNull(pg);
            if (page.isEmpty()) {
                break;
            }
            for (CandidateProfile cp : page.getContent()) {
                Optional<double[]> candOpt =
                        jobEmbeddingVectorParser.parseAndNormalize(cp.getEmbeddingVectorJson());
                if (candOpt.isEmpty()) {
                    continue;
                }
                double[] cv = candOpt.get();
                if (cv.length != dim) {
                    continue;
                }
                double cosine = JobGlobalSimilarity.dot(jobVec, cv);
                double hybrid = hybridScore(cosine, job, cp);
                acc.add(new HybridRow(cp.getUserId(), hybrid));
            }
            if (!page.hasNext()) {
                break;
            }
        }

        acc.sort(Comparator.comparingDouble(HybridRow::hybridScore).reversed());
        int cap = Math.min(maxRows, acc.size());
        List<HybridRow> top = acc.subList(0, cap);
        persistCache(jobId, top);
        return top.size();
    }

    /** 遍历已发布职位，逐条重建雇主侧候选人缓存（全量任务用）。 */
    public void rebuildEmployerCachesForAllPublishedJobs() {
        for (Job j : jobRepository.findAllByStatusOrderById(JobStatus.PUBLISHED)) {
            if (j.getCompany() == null) {
                continue;
            }
            try {
                self.rebuildCacheFromEmbeddings(j.getId());
            } catch (Exception e) {
                log.warn("rebuildEmployerCachesForAllPublishedJobs failed jobId={}", j.getId(), e);
            }
        }
    }

    /** 管理员全量重建单职位（不经鉴权）。 */
    public int rebuildCacheForPublishedJobAdmin(Long jobId) {
        return rebuildCacheFromEmbeddings(jobId);
    }

    private List<RecommendCandidateCardDto> toDtosFromCache(List<EmployerJobCandidateRecommendation> cached) {
        List<RecommendCandidateCardDto> out = new ArrayList<>();
        for (EmployerJobCandidateRecommendation row : cached) {
            long uid = row.getUserId();
            User u = userRepository.findById(uid).orElse(null);
            if (u == null) {
                continue;
            }
            Optional<CandidateProfile> prof = candidateProfileRepository.findById(uid);
            String city = prof.map(CandidateProfile::getExpectedCity).orElse(null);
            String years = prof.map(CandidateProfile::getYearsExperience).orElse(null);
            out.add(new RecommendCandidateCardDto(
                    uid,
                    u.getEmail(),
                    u.getDisplayName(),
                    row.getScore(),
                    city,
                    years));
        }
        return out;
    }

    private void persistCache(Long jobId, List<HybridRow> rows) {
        employerJobCacheRepository.deleteByJobId(jobId);
        int rank = 1;
        List<EmployerJobCandidateRecommendation> batch = new ArrayList<>();
        for (HybridRow r : rows) {
            EmployerJobCandidateRecommendation e = new EmployerJobCandidateRecommendation();
            e.setJobId(jobId);
            e.setUserId(r.userId());
            e.setScore(r.hybridScore());
            e.setRank(rank++);
            e.setUpdatedAt(Instant.now());
            batch.add(e);
        }
        employerJobCacheRepository.saveAll(batch);
    }

    /** 向量分 + 期望城市与职位地点粗匹配加成（多路混合简化版） */
    private static double hybridScore(double vectorScore, Job job, CandidateProfile p) {
        double s = vectorScore;
        if (job != null && p != null && roughLocationMatch(job.getLocation(), p.getExpectedCity())) {
            s += 0.12;
        }
        if (s > 1.0) {
            s = 1.0;
        }
        return s;
    }

    private static boolean roughLocationMatch(String jobLoc, String expectedCity) {
        if (jobLoc == null || expectedCity == null) {
            return false;
        }
        String a = jobLoc.trim().toLowerCase();
        String b = expectedCity.trim().toLowerCase();
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        return a.contains(b) || b.contains(a) || a.equals(b);
    }

    private record HybridRow(long userId, double hybridScore) {}
}
