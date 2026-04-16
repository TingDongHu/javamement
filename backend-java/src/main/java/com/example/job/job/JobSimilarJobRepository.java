package com.example.job.job;

import com.example.job.dto.RecommendJobCardDto;
import com.example.job.dto.RecommendJobScoreDto;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface JobSimilarJobRepository extends JpaRepository<JobSimilarJob, JobSimilarJobKey> {

    @Query("SELECT COUNT(DISTINCT s.sourceJobId) FROM JobSimilarJob s")
    long countDistinctSourceJobId();

    @Modifying
    @Query(value = "DELETE FROM job_similar_job", nativeQuery = true)
    void deleteAllRows();

    void deleteBySourceJobId(Long sourceJobId);

    void deleteByTargetJobId(Long targetJobId);

    @Query("""
            select new com.example.job.dto.RecommendJobScoreDto(j.id, j.title, s.score)
            from JobSimilarJob s, Job j
            where s.targetJobId = j.id and s.sourceJobId = :sourceId and j.status = :st
            order by s.rank asc
            """)
    List<RecommendJobScoreDto> findSimilarDtos(
            @Param("sourceId") Long sourceId, @Param("st") JobStatus st, Pageable pageable);

    @Query(
            """
            select new com.example.job.dto.RecommendJobCardDto(
                j.id, j.title, s.score,
                coalesce(nullif(trim(j.companyDisplayName), ''), c.name, ''),
                j.location, j.salaryMin, j.salaryMax, j.jobType, j.industryMacro)
            from JobSimilarJob s, Job j
            left join j.company c
            where s.targetJobId = j.id and s.sourceJobId = :sourceId and j.status = :st
            order by s.rank asc
            """)
    List<RecommendJobCardDto> findSimilarCardDtos(
            @Param("sourceId") Long sourceId, @Param("st") JobStatus st, Pageable pageable);
}
