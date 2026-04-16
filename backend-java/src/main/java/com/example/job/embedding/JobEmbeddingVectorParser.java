package com.example.job.embedding;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 解析 {@code jobs.embedding_vector} JSON（与 Python 回填一致：{@code embedding} 数组）。
 */
@Component
public class JobEmbeddingVectorParser {

    private static final Logger log = LoggerFactory.getLogger(JobEmbeddingVectorParser.class);

    private final ObjectMapper objectMapper;

    public JobEmbeddingVectorParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 解析为向量并做 L2 归一化（余弦相似度 = 归一化后点积）。
     */
    public Optional<double[]> parseAndNormalize(String embeddingVectorJson) {
        Optional<double[]> raw = parseRaw(embeddingVectorJson);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        double[] v = raw.get();
        double n = l2Norm(v);
        if (n < 1e-12) {
            return Optional.empty();
        }
        for (int i = 0; i < v.length; i++) {
            v[i] /= n;
        }
        return Optional.of(v);
    }

    Optional<double[]> parseRaw(String embeddingVectorJson) {
        if (embeddingVectorJson == null || embeddingVectorJson.isBlank()) {
            return Optional.empty();
        }
        try {
            JsonNode root = objectMapper.readTree(embeddingVectorJson);
            JsonNode arr = root.get("embedding");
            if (arr == null || !arr.isArray() || arr.isEmpty()) {
                return Optional.empty();
            }
            double[] v = new double[arr.size()];
            for (int i = 0; i < arr.size(); i++) {
                v[i] = arr.get(i).asDouble();
            }
            return Optional.of(v);
        } catch (Exception e) {
            log.debug("parse embedding json failed: {}", e.getMessage());
            return Optional.empty();
        }
    }

    static double l2Norm(double[] v) {
        double s = 0;
        for (double x : v) {
            s += x * x;
        }
        return Math.sqrt(s);
    }
}
