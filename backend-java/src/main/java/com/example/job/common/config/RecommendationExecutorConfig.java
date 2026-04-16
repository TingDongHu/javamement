package com.example.job.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

@Configuration
public class RecommendationExecutorConfig {

    @Bean
    public Executor recommendationRebuildExecutor() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "recommendation-rebuild");
            t.setDaemon(true);
            return t;
        });
    }

    @Bean
    public AtomicBoolean recommendationRebuildLock() {
        return new AtomicBoolean(false);
    }
}
