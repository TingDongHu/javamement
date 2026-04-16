package com.example.job.recommendation;

import com.example.job.user.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "candidate_profiles")
@Getter
@Setter
@NoArgsConstructor
public class CandidateProfile {

    @Id
    private Long userId;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @MapsId
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "expected_city", length = 128)
    private String expectedCity;

    @Column(name = "expected_industry", length = 128)
    private String expectedIndustry;

    @Column(name = "years_experience", length = 32)
    private String yearsExperience;

    @Column(name = "expected_salary_min")
    private Integer expectedSalaryMin;

    @Column(name = "expected_salary_max")
    private Integer expectedSalaryMax;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    /** 与 jobs.embedding_vector 相同 JSON：model、dim、embedding[]；供雇主推荐预计算 */
    @Column(name = "embedding_vector", columnDefinition = "text")
    private String embeddingVectorJson;
}
