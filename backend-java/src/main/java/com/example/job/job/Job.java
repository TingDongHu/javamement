package com.example.job.job;

import com.example.job.company.Company;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "jobs")
@Getter
@Setter
@NoArgsConstructor
public class Job {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 512)
    private String title;

    @Column(columnDefinition = "text")
    private String description;

    /** LLM 生成的匹配用短摘要（能力、技术栈、硬性要求）；用于向量匹配时聚焦 JD 重点 */
    @Column(name = "matching_summary", columnDefinition = "text")
    private String matchingSummary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private JobStatus status = JobStatus.DRAFT;

    @Column(name = "salary_min")
    private Integer salaryMin;

    @Column(name = "salary_max")
    private Integer salaryMax;

    @Column(length = 256)
    private String location;

    @Column(name = "job_type", length = 64)
    private String jobType;

    /** 行业/领域，用于筛选与推荐文本 */
    @Column(length = 128)
    private String industry;

    /** 行业大类（如「互联网」），与 job_type 小类配合浏览筛选 */
    @Column(name = "industry_category", length = 128)
    private String industryCategory;

    /** 规范行业大类（如 IT/互联网），由脚本或运营统一；细类仍见 industry / industry_category */
    @Column(name = "industry_macro", length = 128)
    private String industryMacro;

    @Column(name = "click_count", nullable = false)
    private long clickCount;

    /**
     * 展示用公司/雇主名称；非空时 API 的 companyName 优先用此字段，否则用 {@link com.example.job.company.Company#getName()}。
     * 用于种子脚本大量职位共用同一 Company 实体时的差异化展示。
     */
    @Column(name = "company_display_name", length = 256)
    private String companyDisplayName;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    /** pgvector 可选：阶段三写入，阶段一可为空 */
    @Column(name = "embedding_vector", columnDefinition = "text")
    private String embeddingVectorJson;
}
