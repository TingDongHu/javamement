package com.example.job.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 调用 algorithm-python 的 /api/py/llm/chat（密钥与模型仅配置在 Python .env）。
 */
@Service
public class PythonLlmClient {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Value("${app.python.base-url:http://127.0.0.1:5000}")
    private String pythonBaseUrl;

    @Value("${app.security.api-key:}")
    private String serviceApiKey;

    @Value("${app.python.connect-timeout-ms:10000}")
    private int connectTimeoutMs;

    @Value("${app.python.read-timeout-ms:120000}")
    private int readTimeoutMs;

    public PythonLlmClient(RestTemplate restTemplate, ObjectMapper objectMapper) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
    }

    public String complete(List<Map<String, String>> messages) {
        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/llm/chat";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        if (serviceApiKey != null && !serviceApiKey.isBlank()) {
            headers.set("X-API-Key", serviceApiKey);
        }

        Map<String, Object> body = new HashMap<>();
        body.put("messages", messages);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        ResponseEntity<String> resp;
        try {
            resp = restTemplate.postForEntity(url, entity, String.class);
        } catch (HttpStatusCodeException e) {
            String detail = e.getResponseBodyAsString();
            if (detail != null && !detail.isBlank()) {
                try {
                    JsonNode n = objectMapper.readTree(detail);
                    if (n.hasNonNull("code")) {
                        String code = n.get("code").asText();
                        String err = n.hasNonNull("error") ? n.get("error").asText() : detail;
                        detail = code + ": " + err;
                    } else if (n.hasNonNull("error")) {
                        detail = n.get("error").asText();
                    }
                } catch (Exception ignored) {
                    if (detail.length() > 480) {
                        detail = detail.substring(0, 480) + "…";
                    }
                }
            } else {
                detail = e.getStatusCode().toString();
            }
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "python_llm_http: " + detail);
        } catch (ResourceAccessException e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "python_llm_unreachable: " + e.getMessage());
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "python_llm_error: " + e.getMessage());
        }
        if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY,
                    "python_llm_error: http_" + resp.getStatusCode().value());
        }
        try {
            JsonNode root = objectMapper.readTree(resp.getBody());
            if (root.hasNonNull("error")) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        root.path("error").asText("llm_error"));
            }
            return root.path("content").asText("");
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "python_llm_parse_error");
        }
    }

    /** 消费 Python /api/py/llm/chat/stream 的 SSE（data: {"c":"..."} / [DONE]）。 */
    public void streamComplete(List<Map<String, String>> messages, Consumer<String> onDelta) {
        String url = pythonBaseUrl.replaceAll("/$", "") + "/api/py/llm/chat/stream";
        try {
            HttpClient client =
                    HttpClient.newBuilder()
                            .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                            .build();
            Map<String, Object> body = new HashMap<>();
            body.put("messages", messages);
            String json = objectMapper.writeValueAsString(body);
            HttpRequest.Builder rb =
                    HttpRequest.newBuilder()
                            .uri(URI.create(url))
                            .timeout(Duration.ofMillis(readTimeoutMs))
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(json));
            if (serviceApiKey != null && !serviceApiKey.isBlank()) {
                rb.header("X-API-Key", serviceApiKey);
            }
            HttpResponse<InputStream> resp =
                    client.send(rb.build(), HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() >= 400) {
                String err;
                try (InputStream in = resp.body();
                        BufferedReader br =
                                new BufferedReader(
                                        new InputStreamReader(in, StandardCharsets.UTF_8))) {
                    err = br.lines().reduce("", (a, b) -> a + "\n" + b);
                }
                throw new ResponseStatusException(
                        HttpStatus.BAD_GATEWAY,
                        "python_llm_stream_http_" + resp.statusCode() + ": " + err);
            }
            try (BufferedReader br =
                    new BufferedReader(
                            new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (!line.startsWith("data: ")) {
                        continue;
                    }
                    String data = line.substring(6).trim();
                    if ("[DONE]".equals(data)) {
                        break;
                    }
                    JsonNode node = objectMapper.readTree(data);
                    if (node.hasNonNull("error")) {
                        throw new ResponseStatusException(
                                HttpStatus.BAD_GATEWAY,
                                node.path("error").asText("stream_error"));
                    }
                    if (node.has("c")) {
                        onDelta.accept(node.get("c").asText(""));
                    }
                }
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_GATEWAY, "python_llm_stream_error: " + e.getMessage());
        }
    }
}
