package com.example.job.messaging;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ConversationRepository extends JpaRepository<Conversation, Long> {

    Optional<Conversation> findByApplication_Id(Long applicationId);

    @Query(
            """
            SELECT c FROM Conversation c
            JOIN FETCH c.application a
            JOIN FETCH a.job j
            LEFT JOIN FETCH j.company
            JOIN FETCH c.employer
            WHERE c.candidate.id = :uid
            ORDER BY c.lastMessageAt DESC
            """)
    List<Conversation> findAllForCandidate(@Param("uid") Long uid);

    @Query(
            """
            SELECT c FROM Conversation c
            JOIN FETCH c.application a
            JOIN FETCH a.job j
            LEFT JOIN FETCH j.company
            JOIN FETCH c.candidate
            WHERE c.employer.id = :uid
            ORDER BY c.lastMessageAt DESC
            """)
    List<Conversation> findAllForEmployer(@Param("uid") Long uid);
}
