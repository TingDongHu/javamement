package com.example.job.application;

import com.example.job.messaging.MessagingService;
import com.example.job.company.Company;
import com.example.job.company.CompanyRepository;
import com.example.job.dto.ApplicationDto;
import com.example.job.dto.ApplyRequest;
import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.job.JobStatus;
import com.example.job.resume.ResumeRepository;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
public class ApplicationService {

    private final JobApplicationRepository applicationRepository;
    private final JobRepository jobRepository;
    private final UserRepository userRepository;
    private final ResumeRepository resumeRepository;
    private final CompanyRepository companyRepository;
    private final MessagingService messagingService;

    public ApplicationService(
            JobApplicationRepository applicationRepository,
            JobRepository jobRepository,
            UserRepository userRepository,
            ResumeRepository resumeRepository,
            CompanyRepository companyRepository,
            MessagingService messagingService) {
        this.applicationRepository = applicationRepository;
        this.jobRepository = jobRepository;
        this.userRepository = userRepository;
        this.resumeRepository = resumeRepository;
        this.companyRepository = companyRepository;
        this.messagingService = messagingService;
    }

    @Transactional
    public ApplicationDto apply(UserPrincipal principal, Long jobId, ApplyRequest req) {
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        Job job = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (job.getStatus() != JobStatus.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "job_not_open");
        }
        User candidate = userRepository.findById(principal.id()).orElseThrow();
        if (applicationRepository.existsByJob_IdAndCandidate_Id(jobId, principal.id())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already_applied");
        }
        JobApplicationEntity app = new JobApplicationEntity();
        app.setJob(job);
        app.setCandidate(candidate);
        app.setCoverLetter(req != null ? req.coverLetter() : null);
        app.setStatus(ApplicationStatus.SUBMITTED);
        resumeRepository.findByUser_Id(principal.id()).ifPresent(app::setResume);
        applicationRepository.save(app);
        applicationRepository
                .findByIdLoadedForMessaging(app.getId())
                .ifPresent(messagingService::ensureConversationForApplication);
        return toDto(app);
    }

    @Transactional(readOnly = true)
    public List<ApplicationDto> myApplications(UserPrincipal principal) {
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        return applicationRepository.findByCandidate_IdOrderByCreatedAtDesc(principal.id()).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ApplicationDto> listForEmployerJob(UserPrincipal principal, Long jobId) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "employer_only");
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "no_company"));
        Job job = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (job.getCompany() == null || !job.getCompany().getId().equals(c.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return applicationRepository.findByJob_IdOrderByCreatedAtDesc(jobId).stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional
    public ApplicationDto updateStatus(UserPrincipal principal, Long applicationId, ApplicationStatus status) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "employer_only");
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "no_company"));
        JobApplicationEntity app = applicationRepository
                .findById(applicationId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (app.getJob().getCompany() == null || !app.getJob().getCompany().getId().equals(c.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        app.setStatus(status);
        return toDto(app);
    }

    private ApplicationDto toDto(JobApplicationEntity app) {
        return new ApplicationDto(
                app.getId(),
                app.getJob().getId(),
                app.getJob().getTitle(),
                app.getCandidate().getId(),
                app.getCandidate().getEmail(),
                app.getStatus(),
                app.getCreatedAt());
    }
}
