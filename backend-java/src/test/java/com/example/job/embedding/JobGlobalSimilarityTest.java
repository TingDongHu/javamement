package com.example.job.embedding;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobGlobalSimilarityTest {

    @Test
    void topKCosine_prefersMostAlignedNeighbor() {
        // 三维单位向量（已 L2 归一化）
        double[][] rows = {
            {1, 0, 0},
            {1, 0, 0}, // 与 row0 完全相同（应被排除）
            {0, 1, 0},
            {0, 0, 1}
        };
        long[] ids = {10L, 11L, 12L, 13L};
        List<JobGlobalSimilarity.ScoredTarget> t0 =
                JobGlobalSimilarity.topKCosine(rows, ids, 0, 2);
        assertEquals(2, t0.size());
        // source 0 与 1 同向但 j!=i，故 11 应排第一（score=1）；其次 12 或 13（score=0）
        assertEquals(11L, t0.get(0).targetJobId());
        assertEquals(1.0, t0.get(0).score(), 1e-9);
    }

    @Test
    void dot_matchesCosineForNormalizedVectors() {
        double[] a = {3.0 / 5, 4.0 / 5};
        double[] b = {4.0 / 5, 3.0 / 5};
        double d = JobGlobalSimilarity.dot(a, b);
        assertTrue(d > 0.9 && d < 1.0);
    }
}
