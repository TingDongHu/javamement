package com.example.job.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * 按配置清理过期 AI 会话（级联删除消息）。
 */
@Component
public class AiConversationRetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(AiConversationRetentionScheduler.class);

    private final AiConversationRepository conversationRepository;

    @Value("${app.ai.conversation-retention-days:90}")
    private int retentionDays;

    public AiConversationRetentionScheduler(AiConversationRepository conversationRepository) {
        this.conversationRepository = conversationRepository;
    }

    @Scheduled(cron = "${app.ai.retention-cron:0 30 3 * * *}")
    @Transactional
    public void purgeOldConversations() {
        if (retentionDays <= 0) {
            return;
        }
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        long n = conversationRepository.deleteByCreatedAtBefore(cutoff);
        if (n > 0) {
            log.info("Purged {} ai_conversation rows older than {} days", n, retentionDays);
        }
    }
}
