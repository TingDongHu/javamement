package com.example.job.recommendation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class RecommendationRefreshService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationRefreshService.class);

    private final RecommendationMutationService recommendationMutationService;
    private final RecommendationRebuildRunRepository rebuildRunRepository;
    private final Executor rebuildExecutor;
    private final AtomicBoolean rebuildLock;

    public RecommendationRefreshService(
            RecommendationMutationService recommendationMutationService,
            RecommendationRebuildRunRepository rebuildRunRepository,
            @Qualifier("recommendationRebuildExecutor") Executor rebuildExecutor,
            @Qualifier("recommendationRebuildLock") AtomicBoolean rebuildLock) {
        this.recommendationMutationService = recommendationMutationService;
        this.rebuildRunRepository = rebuildRunRepository;
        this.rebuildExecutor = rebuildExecutor;
        this.rebuildLock = rebuildLock;
    }

    public long scheduleFullRebuild() {
        return scheduleFullRebuild(RecommendationRebuildScope.BOTH);
    }

    public long scheduleFullRebuild(RecommendationRebuildScope scope) {
        if (!rebuildLock.compareAndSet(false, true)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "rebuild_in_progress");
        }
        RecommendationRebuildRun run = new RecommendationRebuildRun();
        run.setStatus("RUNNING");
        run = rebuildRunRepository.save(run);
        long runId = run.getId();
        rebuildExecutor.execute(
                () -> {
                    try {
                        recommendationMutationService.performFullRebuild(runId, scope);
                    } catch (Exception e) {
                        log.error("Full recommendation rebuild failed", e);
                        recommendationMutationService.markRunFailed(
                                runId, e.getMessage() != null ? e.getMessage() : "error");
                    } finally {
                        rebuildLock.set(false);
                    }
                });
        return runId;
    }

    /**
     * 仅清空推荐缓存表，不重算。与全量任务互斥（全量进行中时返回 409）。
     */
    public void clearCaches(RecommendationRebuildScope scope) {
        if (!rebuildLock.compareAndSet(false, true)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "rebuild_in_progress");
        }
        try {
            recommendationMutationService.clearCaches(scope);
        } finally {
            rebuildLock.set(false);
        }
    }

    public void recomputeForUser(Long userId) {
        recommendationMutationService.recomputeForUser(userId);
    }

    public void recomputeForJob(Long jobId) {
        recommendationMutationService.recomputeForJob(jobId);
    }

    public RecommendationRebuildRun getRun(long id) {
        return recommendationMutationService.getRun(id);
    }

    public RecommendationRebuildRun getLatestRun() {
        return recommendationMutationService.getLatestRun();
    }
}
