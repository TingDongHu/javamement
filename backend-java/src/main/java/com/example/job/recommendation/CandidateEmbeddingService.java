package com.example.job.recommendation;

import com.example.job.user.User;
import com.example.job.user.UserRepository;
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
 * 候选人「期望+简历」文本的单次嵌入，写入 {@link CandidateProfile#embeddingVectorJson}（与 jobs.embedding_vector JSON 结构一致）。
 */
@Service
public class CandidateEmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(CandidateEmbeddingService.class);

    private final CandidateRecommendTextBuilder candidateRecommendTextBuilder;
    private final CandidateProfileRepository candidateProfileRepository;
    private final UserRepository userRepository;
    private final RecommendationService recommendationService;
    private final ObjectMapper objectMapper;

    public CandidateEmbeddingService(
            CandidateRecommendTextBuilder candidateRecommendTextBuilder,
            CandidateProfileRepository candidateProfileRepository,
            UserRepository userRepository,
            RecommendationService recommendationService,
            ObjectMapper objectMapper) {
        this.candidateRecommendTextBuilder = candidateRecommendTextBuilder;
        this.candidateProfileRepository = candidateProfileRepository;
        this.userRepository = userRepository;
        this.recommendationService = recommendationService;
        this.objectMapper = objectMapper;
    }

    /**
     * 根据当前简历/资料生成文本并嵌入；文本为空则清空向量。
     */
    @Transactional
    public void embedAndSave(Long userId) {
        String pack = candidateRecommendTextBuilder.buildForUser(userId);
        if (pack == null || pack.isBlank()) {
            clearEmbedding(userId);
            return;
        }
        Optional<Map<String, Object>> rawOpt = recommendationService.embedTextsRaw(List.of(pack));
        if (rawOpt.isEmpty()) {
            log.warn("embedAndSave: empty response userId={}", userId);
            return;
        }
        Map<String, Object> raw = rawOpt.get();
        Object embObj = raw.get("embeddings");
        if (!(embObj instanceof List<?> list) || list.isEmpty()) {
            log.warn("embedAndSave: no embeddings userId={}", userId);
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
        String json = toStorageJson(model, vec);
        CandidateProfile p = getOrCreateProfile(userId);
        p.setEmbeddingVectorJson(json);
        p.setUpdatedAt(java.time.Instant.now());
        candidateProfileRepository.save(p);
    }

    @Transactional
    public void clearEmbedding(Long userId) {
        candidateProfileRepository
                .findById(userId)
                .ifPresent(
                        p -> {
                            p.setEmbeddingVectorJson(null);
                            p.setUpdatedAt(java.time.Instant.now());
                            candidateProfileRepository.save(p);
                        });
    }

    private CandidateProfile getOrCreateProfile(Long userId) {
        return candidateProfileRepository
                .findById(userId)
                .orElseGet(
                        () -> {
                            User u =
                                    userRepository
                                            .findById(userId)
                                            .orElseThrow(
                                                    () ->
                                                            new IllegalStateException(
                                                                    "user not found: " + userId));
                            CandidateProfile cp = new CandidateProfile();
                            cp.setUser(u);
                            return cp;
                        });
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
