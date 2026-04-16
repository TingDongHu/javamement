package com.example.job.recommendation;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface EmployerJobCandidateRecommendationRepository extends JpaRepository<EmployerJobCandidateRecommendation, EJCRId> {

    @Query(
            """
            SELECT CASE WHEN COUNT(e) > 0 THEN true ELSE false END
            FROM EmployerJobCandidateRecommendation e
            WHERE e.userId = :userId
            AND e.jobId IN (SELECT j.id FROM Job j WHERE j.company.id = :companyId)
            """)
    boolean existsByUserIdAndCompanyId(@Param("userId") Long userId, @Param("companyId") Long companyId);

    List<EmployerJobCandidateRecommendation> findByJobIdOrderByRankAsc(Long jobId, Pageable pageable);

    @Transactional
    @Modifying
    @Query("DELETE FROM EmployerJobCandidateRecommendation e WHERE e.jobId = :jobId")
    void deleteByJobId(@Param("jobId") Long jobId);

    @Transactional
    @Modifying
    @Query(value = "DELETE FROM employer_job_candidate_recommendation", nativeQuery = true)
    void deleteAllRows();
}
