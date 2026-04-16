package com.example.job.recommendation;

import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.job.JobStatus;
import com.example.job.user.User;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class RecommendationService {

    private static final Logger log = LoggerFactory.getLogger(RecommendationService.class);

    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final CandidateRecommendTextBuilder candidateRecommendTextBuilder;
    private final RestTemplate restTemplate;

    @Value("${app.python.base-url:http://127.0.0.1:5000}")
    private String pythonBaseUrl;

    @Value("${app.security.api-key:}")
    private String serviceApiKey;

    public RecommendationService(
            JobRepository jobRepository,
            UserRepository userRepository,
            CandidateRecommendTextBuilder candidateRecommendTextBuilder,
            RestTemplate restTemplate) {
        this.jobRepository = jobRepository;
        this.userRepository = userRepository;
        this.candidateRecommendTextBuilder = candidateRecommendTextBuilder;
        this.restTemplate = restTemplate;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> jobToRecommendPayload(Job j) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", j.getId());
        m.put("title", j.getTitle());
        String ind = j.getIndustry();
        String desc;
        if (j.getMatchingSummary() != null && !j.getMatchingSummary().isBlank()) {
            desc = j.getMatchingSummary().trim();
            if (ind != null && !ind.isBlank()) {
                desc = "[行业:" + ind.trim() + "]\n" + desc;
            }
        } else {
            desc = j.getDescription() != null ? j.getDescription() : "";
            if (ind != null && !ind.isBlank()) {
                desc = "[行业:" + ind + "]\n" + desc;
            }
        }
        m.put("description", desc);
        return m;
    }

    /**
     * 与 {@link #jobToRecommendPayload(Job)} 同一套标题+描述/摘要逻辑，供职位向量嵌入与候选人推荐一致。
     */
    public String buildJobEmbeddingText(Job j) {
        if (j == null) {
            return "";
        }
        String title = j.getTitle() != null ? j.getTitle() : "";
        Map<String, Object> m = jobToRecommendPayload(j);
        Object d = m.get("description");
        String desc = d != null ? String.valueOf(d) : "";
        String combined = title.trim() + "\n\n" + desc;
        return combined.trim();
    }

    public Map<String, Object> recommend(String resume, int topK, int maxJobs) {
        var page = jobRepository.findByStatus(
                JobStatus.PUBLISHED, PageRequest.of(0, maxJobs, Sort.by(Sort.Direction.ASC, "id")));
        List<Map<String, Object>> jobs = page.stream().map(this::jobToRecommendPayload).collect(Collectors.toList());

        if (jobs.isEmpty()) {
            return Map.of(
                    "jobs", List.of(),
                    "resume_length", resume.length(),
                    "message", "no jobs in database");
        }

        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/recommend";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (serviceApiKey != null && !serviceApiKey.isBlank()) {
            headers.set("X-API-Key", serviceApiKey);
        }

        Map<String, Object> body = new HashMap<>();
        body.put("resume", resume);
        body.put("top_k", topK);
        body.put("jobs", jobs);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        Map<String, Object> resp = restTemplate.postForObject(url, entity, Map.class);
        return resp != null ? resp : Map.of("jobs", List.of());
    }

    /**
     * 调用 Python {@code POST /api/py/embed}，返回原始响应（含 {@code embeddings}、{@code model}）。
     */
    @SuppressWarnings("unchecked")
    public Optional<Map<String, Object>> embedTextsRaw(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Optional.empty();
        }
        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/embed";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (serviceApiKey != null && !serviceApiKey.isBlank()) {
            headers.set("X-API-Key", serviceApiKey);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("texts", texts);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        try {
            Map<String, Object> resp = restTemplate.postForObject(url, entity, Map.class);
            return Optional.ofNullable(resp);
        } catch (ResourceAccessException e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "python_unreachable: " + e.getMessage(), e);
        } catch (HttpStatusCodeException e) {
            String detail = e.getResponseBodyAsString();
            if (detail != null && detail.length() > 400) {
                detail = detail.substring(0, 400) + "…";
            }
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "python_http_" + e.getStatusCode().value() + ": " + detail,
                    e);
        } catch (RestClientException e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "python_unreachable: " + e.getMessage(), e);
        }
    }

    /**
     * 职位 → 候选人向量匹配，对应 Python /api/py/recommend/candidates-for-job。
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> recommendCandidatesForJob(Job job, int topK, int maxCandidates) {
        if (job == null || topK < 1 || maxCandidates < 1) {
            return List.of();
        }
        Map<String, Object> jobMap = jobToRecommendPayload(job);
        List<Map<String, Object>> cands = new ArrayList<>();
        int pageIdx = 0;
        final int pageSize = 100;
        while (cands.size() < maxCandidates) {
            Page<User> page = userRepository.findByRole(UserRole.CANDIDATE, PageRequest.of(pageIdx++, pageSize));
            if (page.isEmpty()) {
                break;
            }
            for (User u : page) {
                String text = candidateRecommendTextBuilder.buildForUser(u.getId());
                if (text == null || text.isBlank()) {
                    continue;
                }
                Map<String, Object> m = new HashMap<>();
                m.put("user_id", u.getId());
                m.put("text", text);
                cands.add(m);
                if (cands.size() >= maxCandidates) {
                    break;
                }
            }
            if (!page.hasNext()) {
                break;
            }
        }
        if (cands.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "no_candidates_with_resume_text");
        }

        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/recommend/candidates-for-job";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (serviceApiKey != null && !serviceApiKey.isBlank()) {
            headers.set("X-API-Key", serviceApiKey);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("job", jobMap);
        body.put("candidates", cands);
        body.put("top_k", topK);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        Map<String, Object> resp;
        try {
            resp = restTemplate.postForObject(url, entity, Map.class);
        } catch (ResourceAccessException e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "python_unreachable: " + e.getMessage(), e);
        } catch (HttpStatusCodeException e) {
            String detail = e.getResponseBodyAsString();
            if (detail != null && detail.length() > 400) {
                detail = detail.substring(0, 400) + "…";
            }
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "python_http_" + e.getStatusCode().value() + ": " + detail,
                    e);
        } catch (RestClientException e) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "python_unreachable: " + e.getMessage(), e);
        }
        if (resp == null || !(resp.get("candidates") instanceof List<?> raw)) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "python_invalid_response: missing candidates");
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : raw) {
            if (o instanceof Map<?, ?> m) {
                out.add((Map<String, Object>) m);
            }
        }
        return out;
    }

    /**
     * 职位两两相似（批量），对应 Python /api/py/recommend/job-similar-batch。
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> jobSimilarBatch(List<Job> publishedJobs, int topK) {
        List<Map<String, Object>> jobs =
                publishedJobs.stream().map(this::jobToRecommendPayload).collect(Collectors.toList());
        if (jobs.isEmpty()) {
            return List.of();
        }
        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/recommend/job-similar-batch";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (serviceApiKey != null && !serviceApiKey.isBlank()) {
            headers.set("X-API-Key", serviceApiKey);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("jobs", jobs);
        body.put("top_k", topK);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        Map<String, Object> resp = restTemplate.postForObject(url, entity, Map.class);
        if (resp == null || !(resp.get("edges") instanceof List<?> raw)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : raw) {
            if (o instanceof Map<?, ?> m) {
                out.add((Map<String, Object>) m);
            }
        }
        return out;
    }

    /**
     * 单个职位相对一批候选职位的相似 Top-K，对应 Python /api/py/recommend/job-similar-one。
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> jobSimilarOne(Job source, List<Job> candidates, int topK) {
        if (source == null || candidates == null || candidates.isEmpty() || topK < 1) {
            return List.of();
        }
        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/recommend/job-similar-one";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (serviceApiKey != null && !serviceApiKey.isBlank()) {
            headers.set("X-API-Key", serviceApiKey);
        }
        Map<String, Object> body = new HashMap<>();
        body.put("source", jobToRecommendPayload(source));
        body.put(
                "candidates",
                candidates.stream().map(this::jobToRecommendPayload).collect(Collectors.toList()));
        body.put("top_k", topK);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        Map<String, Object> resp = restTemplate.postForObject(url, entity, Map.class);
        if (resp == null || !(resp.get("similar") instanceof List<?> raw)) {
            return List.of();
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : raw) {
            if (o instanceof Map<?, ?> m) {
                out.add((Map<String, Object>) m);
            }
        }
        return out;
    }

    /**
     * GET {@code /api/py/ready}（无需鉴权），用于雇主推荐等场景：仅在算法服务 READY 时尝试嵌入自愈。
     */
    public boolean isPythonEmbeddingReady() {
        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/ready";
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(3)).GET();
            if (serviceApiKey != null && !serviceApiKey.isBlank()) {
                b.header("X-API-Key", serviceApiKey);
            }
            HttpResponse<String> resp =
                    HttpClient.newHttpClient()
                            .send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() != 200) {
                return false;
            }
            String body = resp.body();
            return body != null && body.contains("\"READY\"");
        } catch (Exception e) {
            log.debug("isPythonEmbeddingReady: {}", e.toString());
            return false;
        }
    }
}
