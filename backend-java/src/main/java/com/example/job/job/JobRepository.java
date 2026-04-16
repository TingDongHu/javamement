package com.example.job.job;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface JobRepository extends JpaRepository<Job, Long> {

    long countByStatus(JobStatus status);

    @Query("select j from Job j where j.status = :st order by j.id")
    List<Job> findAllByStatusOrderById(@Param("st") JobStatus st);

    Page<Job> findByStatus(JobStatus status, Pageable pageable);

    /**
     * 已发布职位按 id 游标分页（id &gt; afterId），用于相似缓存全量重建，避免 offset 在大表上不稳定或漏页。
     */
    Page<Job> findByStatusAndIdGreaterThan(JobStatus status, Long afterId, Pageable pageable);

    Page<Job> findByCompanyId(Long companyId, Pageable pageable);

    List<Job> findByCompany_Id(Long companyId);

    @Query("""
            SELECT j FROM Job j
            WHERE j.status = :status
            AND (:keyword IS NULL OR :keyword = ''
                OR LOWER(j.title) LIKE LOWER(CONCAT('%', :keyword, '%'))
                OR LOWER(j.description) LIKE LOWER(CONCAT('%', :keyword, '%')))
            AND (:location IS NULL OR :location = '' OR j.location = :location)
            AND (:salaryMin IS NULL OR j.salaryMax IS NULL OR j.salaryMax >= :salaryMin)
            AND (:salaryMax IS NULL OR j.salaryMin IS NULL OR j.salaryMin <= :salaryMax)
            AND (:industry IS NULL OR :industry = '' OR LOWER(j.industry) LIKE LOWER(CONCAT('%', :industry, '%')))
            AND (:industryCategory IS NULL OR :industryCategory = '' OR j.industryCategory = :industryCategory)
            AND (:industryMacro IS NULL OR :industryMacro = '' OR j.industryMacro = :industryMacro)
            AND (:jobType IS NULL OR :jobType = '' OR j.jobType = :jobType)
            """)
    Page<Job> searchPublished(
            @Param("status") JobStatus status,
            @Param("keyword") String keyword,
            @Param("location") String location,
            @Param("salaryMin") Integer salaryMin,
            @Param("salaryMax") Integer salaryMax,
            @Param("industry") String industry,
            @Param("industryCategory") String industryCategory,
            @Param("industryMacro") String industryMacro,
            @Param("jobType") String jobType,
            Pageable pageable);

    List<Job> findByStatusOrderByClickCountDesc(JobStatus status, Pageable pageable);

    @Query("SELECT DISTINCT j.location FROM Job j WHERE j.status = :st AND j.location IS NOT NULL ORDER BY j.location")
    List<String> findDistinctLocations(@Param("st") JobStatus st);

    @Query("SELECT DISTINCT j.industryCategory FROM Job j WHERE j.status = :st AND j.industryCategory IS NOT NULL ORDER BY j.industryCategory")
    List<String> findDistinctIndustryCategories(@Param("st") JobStatus st);

    @Query("SELECT DISTINCT j.industryMacro FROM Job j WHERE j.status = :st AND j.industryMacro IS NOT NULL ORDER BY j.industryMacro")
    List<String> findDistinctIndustryMacros(@Param("st") JobStatus st);

    @Query("SELECT DISTINCT j.jobType FROM Job j WHERE j.status = :st AND j.jobType IS NOT NULL ORDER BY j.jobType")
    List<String> findDistinctJobTypes(@Param("st") JobStatus st);

    @Modifying(clearAutomatically = true)
    @Query("UPDATE Job j SET j.clickCount = j.clickCount + 1 WHERE j.id = :id AND j.status = :status")
    int incrementClickCount(@Param("id") Long id, @Param("status") JobStatus status);

    @Query(
            """
            SELECT j.id FROM Job j
            WHERE j.status = :st
            AND (j.embeddingVectorJson IS NULL OR j.embeddingVectorJson = '')
            ORDER BY j.id""")
    List<Long> findIdsByStatusMissingEmbedding(@Param("st") JobStatus st);

    @Query(
            """
            SELECT j.id FROM Job j
            WHERE (j.embeddingVectorJson IS NULL OR j.embeddingVectorJson = '')
            ORDER BY j.id""")
    List<Long> findIdsMissingEmbeddingAnyStatus();
}
