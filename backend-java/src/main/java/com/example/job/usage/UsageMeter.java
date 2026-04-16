package com.example.job.usage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(
        name = "usage_meter",
        uniqueConstraints = @UniqueConstraint(
                columnNames = {"tenant_id", "metric", "period_start"}))
@Getter
@Setter
@NoArgsConstructor
public class UsageMeter {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tenant_id", length = 64)
    private String tenantId;

    @Column(nullable = false, length = 64)
    private String metric;

    @Column(name = "metric_value", nullable = false)
    private Long metricValue;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;
}
