package com.example.job.ai;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 按分钟桶的简单限流（内存），用于公开 AI；生产可换 Redis/Bucket4j。
 */
@Component
public class PublicAiRateLimiter {

    private static final int MAX_PER_MINUTE = 40;

    private final ConcurrentHashMap<String, AtomicInteger> bucket = new ConcurrentHashMap<>();

    public boolean allow(String key) {
        long minute = Instant.now().getEpochSecond() / 60;
        String k = key + ":" + minute;
        int n = bucket.computeIfAbsent(k, x -> new AtomicInteger(0)).incrementAndGet();
        if (bucket.size() > 5000) {
            bucket.keySet().removeIf(s -> !s.endsWith(":" + minute) && !s.endsWith(":" + (minute - 1)));
        }
        return n <= MAX_PER_MINUTE;
    }
}
