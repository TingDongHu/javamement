package com.example.job.messaging;

import com.example.job.application.JobApplicationEntity;
import com.example.job.application.JobApplicationRepository;
import com.example.job.dto.ConversationSummaryDto;
import com.example.job.dto.JobMessageDto;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;

@Service
public class MessagingService {

    private static final Logger log = LoggerFactory.getLogger(MessagingService.class);

    private final JobApplicationRepository applicationRepository;
    private final ConversationRepository conversationRepository;
    private final JobMessageRepository jobMessageRepository;
    private final UserRepository userRepository;

    public MessagingService(
            JobApplicationRepository applicationRepository,
            ConversationRepository conversationRepository,
            JobMessageRepository jobMessageRepository,
            UserRepository userRepository) {
        this.applicationRepository = applicationRepository;
        this.conversationRepository = conversationRepository;
        this.jobMessageRepository = jobMessageRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public List<ConversationSummaryDto> listMine(UserPrincipal principal) {
        if (principal.role() == UserRole.CANDIDATE) {
            return conversationRepository.findAllForCandidate(principal.id()).stream()
                    .map(this::toSummaryAsCandidate)
                    .toList();
        }
        if (principal.role() == UserRole.EMPLOYER) {
            return conversationRepository.findAllForEmployer(principal.id()).stream()
                    .map(this::toSummaryAsEmployer)
                    .toList();
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }

    private ConversationSummaryDto toSummaryAsCandidate(Conversation c) {
        return new ConversationSummaryDto(
                c.getId(),
                c.getApplication().getId(),
                c.getJob().getId(),
                c.getJob().getTitle(),
                c.getEmployer().getEmail(),
                c.getLastMessageAt());
    }

    private ConversationSummaryDto toSummaryAsEmployer(Conversation c) {
        return new ConversationSummaryDto(
                c.getId(),
                c.getApplication().getId(),
                c.getJob().getId(),
                c.getJob().getTitle(),
                c.getCandidate().getEmail(),
                c.getLastMessageAt());
    }

    @Transactional(readOnly = true)
    public List<JobMessageDto> listMessages(UserPrincipal principal, Long applicationId, Long afterId) {
        JobApplicationEntity app = loadApplicationForParticipant(principal, applicationId);
        Conversation conv =
                conversationRepository.findByApplication_Id(app.getId()).orElse(null);
        if (conv == null) {
            return List.of();
        }
        List<JobMessage> list =
                afterId != null && afterId > 0
                        ? jobMessageRepository.findByConversation_IdAndIdGreaterThanOrderByCreatedAtAsc(
                                conv.getId(), afterId)
                        : jobMessageRepository.findByConversation_IdOrderByCreatedAtAsc(conv.getId());
        return list.stream()
                .map(m -> new JobMessageDto(
                        m.getId(), m.getSender().getId(), m.getBody(), m.getCreatedAt(), m.getReadAt()))
                .toList();
    }

    @Transactional
    public JobMessageDto sendMessage(UserPrincipal principal, Long applicationId, String body) {
        if (body == null || body.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "body required");
        }
        if (body.length() > 16000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "body too long");
        }
        JobApplicationEntity app = loadApplicationForParticipant(principal, applicationId);
        User sender = userRepository.findById(principal.id()).orElseThrow();
        Conversation conv = conversationRepository
                .findByApplication_Id(app.getId())
                .orElseGet(() -> createConversation(app));

        JobMessage m = new JobMessage();
        m.setConversation(conv);
        m.setSender(sender);
        m.setBody(body.trim());
        jobMessageRepository.save(m);
        conv.setLastMessageAt(Instant.now());
        conversationRepository.save(conv);

        return new JobMessageDto(m.getId(), sender.getId(), m.getBody(), m.getCreatedAt(), m.getReadAt());
    }

    /**
     * 投递成功后创建会话，使双方无需先发消息即可在「消息」列表中看到线程。
     */
    @Transactional
    public void ensureConversationForApplication(JobApplicationEntity app) {
        if (conversationRepository.findByApplication_Id(app.getId()).isPresent()) {
            return;
        }
        if (app.getJob().getCompany() == null) {
            log.warn(
                    "Skip conversation for application {}: job {} has no company",
                    app.getId(),
                    app.getJob().getId());
            return;
        }
        createConversation(app);
    }

    private Conversation createConversation(JobApplicationEntity app) {
        if (app.getJob().getCompany() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "job_has_no_company");
        }
        User employer = app.getJob().getCompany().getOwner();
        Conversation c = new Conversation();
        c.setApplication(app);
        c.setCandidate(app.getCandidate());
        c.setEmployer(employer);
        c.setJob(app.getJob());
        c.setLastMessageAt(Instant.now());
        return conversationRepository.save(c);
    }

    private JobApplicationEntity loadApplicationForParticipant(UserPrincipal principal, Long applicationId) {
        JobApplicationEntity app = applicationRepository
                .findByIdWithJobCompanyOwner(applicationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (principal.role() == UserRole.CANDIDATE) {
            if (!app.getCandidate().getId().equals(principal.id())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            return app;
        }
        if (principal.role() == UserRole.EMPLOYER) {
            if (app.getJob().getCompany() == null
                    || !app.getJob().getCompany().getOwner().getId().equals(principal.id())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            return app;
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
