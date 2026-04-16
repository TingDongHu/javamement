package com.example.job.usage;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/**
 * 多租户/商业化：按日聚合 embed 或 recommend 调用次数（可按需扩展）。
 */
@Service
public class UsageMeteringService {

    private final UsageMeterRepository usageMeterRepository;

    public UsageMeteringService(UsageMeterRepository usageMeterRepository) {
        this.usageMeterRepository = usageMeterRepository;
    }

    @Transactional
    public void increment(String tenantId, String metric, long delta) {
        LocalDate day = LocalDate.now();
        String tid = tenantId != null ? tenantId : "_default";
        UsageMeter row = usageMeterRepository
                .findByTenantIdAndMetricAndPeriodStart(tid, metric, day)
                .orElseGet(() -> {
                    UsageMeter u = new UsageMeter();
                    u.setTenantId(tid);
                    u.setMetric(metric);
                    u.setPeriodStart(day);
                    u.setMetricValue(0L);
                    return u;
                });
        row.setMetricValue(row.getMetricValue() + delta);
        usageMeterRepository.save(row);
    }
}
