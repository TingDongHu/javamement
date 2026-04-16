package com.example.job.embedding;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * 基于已 L2 归一化向量的全局余弦 Top-K（点积即余弦）。
 */
public final class JobGlobalSimilarity {

    private JobGlobalSimilarity() {}

    public record ScoredTarget(long targetJobId, double score) {}

    public static double dot(double[] a, double[] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) {
            s += a[i] * b[i];
        }
        return s;
    }

    /**
     * 对第 {@code sourceIndex} 行，在其余行中取与余弦（点积）最大的 {@code topK} 个目标。
     */
    public static List<ScoredTarget> topKCosine(
            double[][] normalizedRows, long[] jobIds, int sourceIndex, int topK) {
        int n = normalizedRows.length;
        if (n < 2 || topK < 1 || sourceIndex < 0 || sourceIndex >= n) {
            return List.of();
        }
        // 小顶堆保留 score 最大的 K 个（堆顶为当前 K 个里最小分数）
        PriorityQueue<HeapItem> pq =
                new PriorityQueue<>(Comparator.comparingDouble((HeapItem h) -> h.score));
        double[] vi = normalizedRows[sourceIndex];
        for (int j = 0; j < n; j++) {
            if (j == sourceIndex) {
                continue;
            }
            double s = dot(vi, normalizedRows[j]);
            if (pq.size() < topK) {
                pq.offer(new HeapItem(j, s));
            } else if (!pq.isEmpty() && s > pq.peek().score) {
                pq.poll();
                pq.offer(new HeapItem(j, s));
            }
        }
        List<HeapItem> out = new ArrayList<>(pq);
        out.sort(Comparator.comparingDouble((HeapItem h) -> h.score).reversed());
        List<ScoredTarget> result = new ArrayList<>(out.size());
        for (HeapItem h : out) {
            result.add(new ScoredTarget(jobIds[h.index], h.score));
        }
        return result;
    }

    private static final class HeapItem {
        final int index;
        final double score;

        HeapItem(int index, double score) {
            this.index = index;
            this.score = score;
        }
    }
}
