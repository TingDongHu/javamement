package com.example.job.recommendation;

import com.example.job.dto.RecommendJobCardDto;
import com.example.job.job.JobStatus;
import com.example.job.dto.RecommendJobScoreDto;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CandidateJobRecommendationRepository
        extends JpaRepository<CandidateJobRecommendation, CandidateJobRecommendationKey> {

    @Modifying
    @Query(value = "DELETE FROM candidate_job_recommendation", nativeQuery = true)
    void deleteAllRows();

    void deleteByUserId(Long userId);

    @Query("""
            select new com.example.job.dto.RecommendJobScoreDto(j.id, j.title, r.score)
            from CandidateJobRecommendation r, Job j
            where r.jobId = j.id and r.userId = :userId and j.status = :st
            order by r.rank asc
            """)
    List<RecommendJobScoreDto> findForUser(
            @Param("userId") Long userId, @Param("st") JobStatus st, Pageable pageable);

    @Query(
            """
            select new com.example.job.dto.RecommendJobCardDto(
                j.id, j.title, r.score,
                coalesce(nullif(trim(j.companyDisplayName), ''), c.name, ''),
                j.location, j.salaryMin, j.salaryMax, j.jobType, j.industryMacro)
            from CandidateJobRecommendation r, Job j
            left join j.company c
            where r.jobId = j.id and r.userId = :userId and j.status = :st
            order by r.rank asc
            """)
    List<RecommendJobCardDto> findCardDtosForUser(
            @Param("userId") Long userId, @Param("st") JobStatus st, Pageable pageable);
}
