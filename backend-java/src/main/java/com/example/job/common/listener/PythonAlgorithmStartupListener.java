package com.example.job.common.listener;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 启动后探测 algorithm-python 是否可达（GET /api/py/ready，无需鉴权）。
 * 便于发现 app.python.base-url 配置错误、端口未监听或 IPv6/localhost 问题。
 */
@Component
@Profile("!test")
public class PythonAlgorithmStartupListener implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(PythonAlgorithmStartupListener.class);

    @Value("${app.python.base-url:http://127.0.0.1:5000}")
    private String pythonBaseUrl;

    @Value("${app.security.api-key:}")
    private String serviceApiKey;

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        String base = pythonBaseUrl.replaceAll("/$", "");
        String url = base + "/api/py/ready";
        try {
            HttpRequest.Builder b =
                    HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5)).GET();
            if (serviceApiKey != null && !serviceApiKey.isBlank()) {
                b.header("X-API-Key", serviceApiKey);
            }
            HttpResponse<String> resp =
                    HttpClient.newHttpClient().send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            String body = resp.body();
            if (resp.statusCode() == 200 && body != null && body.contains("\"READY\"")) {
                log.info("algorithm-python reachable at {} (READY)", base);
                return;
            }
            if (resp.statusCode() == 503) {
                log.warn(
                        "algorithm-python at {} returned 503 NOT_READY — embedding model still loading or failed to load; employer recommendations may fail until READY",
                        base);
                return;
            }
            log.warn(
                    "algorithm-python at {} returned HTTP {}: {}",
                    base,
                    resp.statusCode(),
                    truncate(body, 240));
        } catch (Exception e) {
            log.warn(
                    "algorithm-python not reachable at {}: {} — check app.python.base-url, firewall, and that Flask is running (e.g. algorithm-python on port 5000).",
                    base,
                    e.getMessage());
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
