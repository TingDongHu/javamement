package com.example.job.recommendation;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface CandidateProfileRepository extends JpaRepository<CandidateProfile, Long> {

    /** 用于诊断：库中已有向量（非 NULL）的候选人档案条数。 */
    long countByEmbeddingVectorJsonIsNotNull();

    Page<CandidateProfile> findByEmbeddingVectorJsonIsNotNull(Pageable pageable);

    @Query(
            """
            SELECT c.userId FROM CandidateProfile c
            WHERE c.embeddingVectorJson IS NULL OR c.embeddingVectorJson = ''
            ORDER BY c.userId""")
    List<Long> findUserIdsMissingEmbedding();
}
