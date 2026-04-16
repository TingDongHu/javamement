package com.example.job.usage;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Optional;

public interface UsageMeterRepository extends JpaRepository<UsageMeter, Long> {

    Optional<UsageMeter> findByTenantIdAndMetricAndPeriodStart(String tenantId, String metric, LocalDate periodStart);
}
