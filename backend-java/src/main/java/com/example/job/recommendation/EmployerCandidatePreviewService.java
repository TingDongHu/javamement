package com.example.job.recommendation;

import com.example.job.application.JobApplicationRepository;
import com.example.job.company.Company;
import com.example.job.company.CompanyRepository;
import com.example.job.resume.Resume;
import com.example.job.resume.ResumeRepository;
import com.example.job.dto.EmployerCandidatePreviewDto;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

@Service
public class EmployerCandidatePreviewService {

    private static final int MAX_RESUME_CHARS = 12000;

    private final CompanyRepository companyRepository;
    private final EmployerJobCandidateRecommendationRepository employerJobCandidateRecommendationRepository;
    private final JobApplicationRepository jobApplicationRepository;
    private final UserRepository userRepository;
    private final CandidateProfileRepository candidateProfileRepository;
    private final ResumeRepository resumeRepository;

    public EmployerCandidatePreviewService(
            CompanyRepository companyRepository,
            EmployerJobCandidateRecommendationRepository employerJobCandidateRecommendationRepository,
            JobApplicationRepository jobApplicationRepository,
            UserRepository userRepository,
            CandidateProfileRepository candidateProfileRepository,
            ResumeRepository resumeRepository) {
        this.companyRepository = companyRepository;
        this.employerJobCandidateRecommendationRepository = employerJobCandidateRecommendationRepository;
        this.jobApplicationRepository = jobApplicationRepository;
        this.userRepository = userRepository;
        this.candidateProfileRepository = candidateProfileRepository;
        this.resumeRepository = resumeRepository;
    }

    @Transactional(readOnly = true)
    public EmployerCandidatePreviewDto preview(long candidateUserId, UserPrincipal principal) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        Company company =
                companyRepository
                        .findByOwner_Id(principal.id())
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "no_company"));
        Long companyId = company.getId();
        boolean allowed =
                employerJobCandidateRecommendationRepository.existsByUserIdAndCompanyId(
                        candidateUserId, companyId)
                        || jobApplicationRepository.existsByCandidate_IdAndJob_Company_Id(
                                candidateUserId, companyId);
        if (!allowed) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_not_accessible");
        }

        User u =
                userRepository
                        .findById(candidateUserId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (u.getRole() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "not_candidate");
        }

        Optional<CandidateProfile> profOpt = candidateProfileRepository.findById(candidateUserId);
        Optional<Resume> resumeOpt = resumeRepository.findByUser_Id(candidateUserId);

        String fullText = resumeOpt.map(Resume::getFullText).orElse(null);
        if (fullText != null && fullText.length() > MAX_RESUME_CHARS) {
            fullText = fullText.substring(0, MAX_RESUME_CHARS) + "…";
        }

        CandidateProfile p = profOpt.orElse(null);
        return new EmployerCandidatePreviewDto(
                candidateUserId,
                u.getDisplayName(),
                u.getEmail(),
                p != null ? p.getExpectedCity() : null,
                p != null ? p.getExpectedIndustry() : null,
                p != null ? p.getYearsExperience() : null,
                p != null ? p.getExpectedSalaryMin() : null,
                p != null ? p.getExpectedSalaryMax() : null,
                resumeOpt.map(Resume::getTitle).orElse(null),
                resumeOpt.map(Resume::getSummaryText).orElse(null),
                fullText);
    }
}
