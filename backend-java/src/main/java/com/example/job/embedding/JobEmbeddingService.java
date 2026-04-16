package com.example.job.embedding;

import com.example.job.recommendation.RecommendationService;

import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 职位标题+描述（或匹配摘要）的单次嵌入，写入 {@link Job#embeddingVectorJson}，与候选人侧 JSON 结构一致。
 */
@Service
public class JobEmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(JobEmbeddingService.class);

    private final JobRepository jobRepository;
    private final RecommendationService recommendationService;
    private final ObjectMapper objectMapper;

    public JobEmbeddingService(
            JobRepository jobRepository,
            RecommendationService recommendationService,
            ObjectMapper objectMapper) {
        this.jobRepository = jobRepository;
        this.recommendationService = recommendationService;
        this.objectMapper = objectMapper;
    }

    /**
     * 按当前职位文本调用 Python embed 并落库；文本为空则清空向量。
     */
    @Transactional
    public void embedAndSave(Long jobId) {
        Job job = jobRepository.findById(jobId).orElse(null);
        if (job == null) {
            return;
        }
        String text = recommendationService.buildJobEmbeddingText(job);
        if (text == null || text.isBlank()) {
            clearEmbedding(job);
            return;
        }
        Optional<Map<String, Object>> rawOpt = recommendationService.embedTextsRaw(List.of(text));
        if (rawOpt.isEmpty()) {
            log.warn("embedAndSave: empty response jobId={}", jobId);
            return;
        }
        Map<String, Object> raw = rawOpt.get();
        Object embObj = raw.get("embeddings");
        if (!(embObj instanceof List<?> list) || list.isEmpty()) {
            log.warn("embedAndSave: no embeddings jobId={}", jobId);
            return;
        }
        Object first = list.get(0);
        List<Double> vec = new ArrayList<>();
        if (first instanceof List<?> inner) {
            for (Object o : inner) {
                if (o instanceof Number n) {
                    vec.add(n.doubleValue());
                }
            }
        }
        if (vec.isEmpty()) {
            return;
        }
        String model = String.valueOf(raw.getOrDefault("model", "unknown"));
        job.setEmbeddingVectorJson(toStorageJson(model, vec));
        jobRepository.save(job);
    }

    @Transactional
    public void clearEmbedding(Long jobId) {
        jobRepository
                .findById(jobId)
                .ifPresent(
                        j -> {
                            j.setEmbeddingVectorJson(null);
                            jobRepository.save(j);
                        });
    }

    private void clearEmbedding(Job job) {
        job.setEmbeddingVectorJson(null);
        jobRepository.save(job);
    }

    private String toStorageJson(String modelName, List<Double> vec) {
        ObjectNode root = objectMapper.createObjectNode();
        root.put("model", modelName);
        root.put("dim", vec.size());
        ArrayNode arr = root.putArray("embedding");
        for (Double d : vec) {
            arr.add(d);
        }
        try {
            return objectMapper.writeValueAsString(root);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
