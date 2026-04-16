package com.example.job.admin;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;

/**
 * 联调测试接口：生产 profile（prod）下不注册。
 */
@RestController
@RequestMapping("/api")
@Profile("!prod")
public class TestAlgoController {

    @Autowired
    private RestTemplate restTemplate;

    @Value("${app.python.base-url:http://127.0.0.1:5000}")
    private String pythonBaseUrl;

    /** 与 Python algorithm-python 的 SERVICE_API_KEY / APP_SECURITY_API_KEY 一致时必填 */
    @Value("${app.security.api-key:}")
    private String serviceApiKey;

    /**
     * 测试接口：调用 Python 算法服务的 /api/py/embed，返回词向量结果。
     */
    @GetMapping("/test-algo")
    public ResponseEntity<Map<String, Object>> testAlgo() {
        String pythonEmbedUrl = pythonBaseUrl.replaceAll("/$", "") + "/api/py/embed";

        Map<String, Object> requestBody = Map.of(
                "texts", List.of("Java 后端开发工程师", "数据分析与机器学习"));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (serviceApiKey != null && !serviceApiKey.isBlank()) {
            headers.set("X-API-Key", serviceApiKey);
        }
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);

        try {
            @SuppressWarnings("rawtypes")
            ResponseEntity<Map> pyResponse = restTemplate.postForEntity(
                    pythonEmbedUrl, entity, Map.class);

            @SuppressWarnings("unchecked")
            Map<String, Object> pyBody = pyResponse.getBody();

            return ResponseEntity.ok(Map.of(
                    "status", "OK",
                    "message", "成功调用 Python embed 接口",
                    "python_response", pyBody != null ? pyBody : Map.of()));
        } catch (Exception e) {
            return ResponseEntity
                    .status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of(
                            "status", "ERROR",
                            "message", "无法连接 Python 服务: " + e.getMessage()));
        }
    }
}
