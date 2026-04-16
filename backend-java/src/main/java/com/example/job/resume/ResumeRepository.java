package com.example.job.resume;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface ResumeRepository extends JpaRepository<Resume, Long> {
    Optional<Resume> findByUser_Id(Long userId);

    @Query(
            "select r from Resume r join fetch r.user u where r.fullText is not null and trim(r.fullText) <>"
                    + " ''")
    List<Resume> findAllWithNonBlankFullText();

    /**
     * 有简历正文、但尚无有效候选人向量（无档案或 embedding 为空）的用户 id，用于雇主推荐在线补嵌。
     */
    @Query(
            """
            SELECT r.user.id FROM Resume r
            WHERE r.fullText IS NOT NULL AND TRIM(r.fullText) <> ''
            AND (
              NOT EXISTS (SELECT 1 FROM CandidateProfile cp WHERE cp.userId = r.user.id)
              OR EXISTS (
                  SELECT 1 FROM CandidateProfile cp
                  WHERE cp.userId = r.user.id
                  AND (cp.embeddingVectorJson IS NULL OR cp.embeddingVectorJson = '')
              )
            )
            ORDER BY r.user.id""")
    Page<Long> findUserIdsWithResumeTextButMissingEmbedding(Pageable pageable);
}
