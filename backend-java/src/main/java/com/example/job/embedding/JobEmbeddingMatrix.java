package com.example.job.embedding;

/**
 * 已 L2 归一化的职位向量矩阵，行与 {@link #jobIds()} 下标对齐。
 */
public record JobEmbeddingMatrix(long[] jobIds, double[][] normalizedRows) {}
