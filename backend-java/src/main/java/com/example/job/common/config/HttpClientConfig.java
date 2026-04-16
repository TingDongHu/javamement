package com.example.job.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

@Configuration
public class HttpClientConfig {

    @Bean
    public RestTemplate restTemplate(
            @Value("${app.python.connect-timeout-ms:2000}") int connectTimeoutMs,
            @Value("${app.python.read-timeout-ms:120000}") int readTimeoutMs,
            TraceContextInterceptor traceContextInterceptor) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeoutMs);
        factory.setReadTimeout(readTimeoutMs);
        RestTemplate restTemplate = new RestTemplate(factory);
        restTemplate.getInterceptors().add(traceContextInterceptor);
        return restTemplate;
    }
}
