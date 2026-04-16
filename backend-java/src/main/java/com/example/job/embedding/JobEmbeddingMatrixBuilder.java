package com.example.job.embedding;

import com.example.job.job.Job;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 从已发布职位列表中筛出有合法、同维向量的条目，构建全局相似度计算用矩阵。
 */
@Component
public class JobEmbeddingMatrixBuilder {

    private static final Logger log = LoggerFactory.getLogger(JobEmbeddingMatrixBuilder.class);

    private final JobEmbeddingVectorParser parser;

    public JobEmbeddingMatrixBuilder(JobEmbeddingVectorParser parser) {
        this.parser = parser;
    }

    /**
     * @return 至少 2 条有效向量时才有值；否则 empty（调用方应打日志提示先回填 embedding）。
     */
    public Optional<JobEmbeddingMatrix> build(List<Job> publishedJobs) {
        if (publishedJobs == null || publishedJobs.isEmpty()) {
            return Optional.empty();
        }
        int expectedDim = -1;
        List<Long> ids = new ArrayList<>();
        List<double[]> rows = new ArrayList<>();
        int skippedEmpty = 0;
        int skippedDim = 0;
        for (Job j : publishedJobs) {
            Optional<double[]> vec = parser.parseAndNormalize(j.getEmbeddingVectorJson());
            if (vec.isEmpty()) {
                skippedEmpty++;
                continue;
            }
            double[] v = vec.get();
            if (expectedDim == -1) {
                expectedDim = v.length;
            } else if (v.length != expectedDim) {
                skippedDim++;
                log.warn(
                        "skip job {} embedding dim {} (expected {}); use one model for all jobs",
                        j.getId(),
                        v.length,
                        expectedDim);
                continue;
            }
            ids.add(j.getId());
            rows.add(v);
        }
        if (ids.size() < 2) {
            log.warn(
                    "not enough jobs with embeddings for global similar (have {}, skipped empty={}, dim_mismatch={})",
                    ids.size(),
                    skippedEmpty,
                    skippedDim);
            return Optional.empty();
        }
        long[] idArr = ids.stream().mapToLong(Long::longValue).toArray();
        double[][] matrix = rows.toArray(new double[0][]);
        log.info(
                "embedding matrix: {} jobs, dim={}, skipped no_embedding={}, dim_mismatch={}",
                idArr.length,
                expectedDim,
                skippedEmpty,
                skippedDim);
        return Optional.of(new JobEmbeddingMatrix(idArr, matrix));
    }
}
