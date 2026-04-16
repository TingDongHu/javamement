package com.example.job.messaging;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface JobMessageRepository extends JpaRepository<JobMessage, Long> {

    List<JobMessage> findByConversation_IdOrderByCreatedAtAsc(Long conversationId);

    List<JobMessage> findByConversation_IdAndIdGreaterThanOrderByCreatedAtAsc(Long conversationId, Long minIdExclusive);
}
