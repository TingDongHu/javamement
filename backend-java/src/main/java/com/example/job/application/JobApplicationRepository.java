package com.example.job.application;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface JobApplicationRepository extends JpaRepository<JobApplicationEntity, Long> {

    @Query(
            """
            SELECT a FROM JobApplicationEntity a
            JOIN FETCH a.job j
            JOIN FETCH j.company c
            JOIN FETCH c.owner
            WHERE a.id = :id
            """)
    Optional<JobApplicationEntity> findByIdWithJobCompanyOwner(@Param("id") Long id);

    /** 含无公司职位（LEFT JOIN company），用于投递后创建会话 */
    @Query(
            """
            SELECT a FROM JobApplicationEntity a
            JOIN FETCH a.job j
            LEFT JOIN FETCH j.company c
            LEFT JOIN FETCH c.owner
            JOIN FETCH a.candidate
            WHERE a.id = :id
            """)
    Optional<JobApplicationEntity> findByIdLoadedForMessaging(@Param("id") Long id);

    boolean existsByJob_IdAndCandidate_Id(Long jobId, Long candidateId);

    List<JobApplicationEntity> findByCandidate_IdOrderByCreatedAtDesc(Long candidateId);

    List<JobApplicationEntity> findByJob_IdOrderByCreatedAtDesc(Long jobId);

    Optional<JobApplicationEntity> findByCandidate_IdAndJob_Id(Long candidateId, Long jobId);

    boolean existsByCandidate_IdAndJob_Company_Id(Long candidateId, Long companyId);
}
