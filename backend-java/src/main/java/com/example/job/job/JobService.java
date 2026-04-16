package com.example.job.job;

import com.example.job.recommendation.EmployerJobCandidateRecommendationRepository;
import com.example.job.recommendation.RecommendationRefreshService;
import com.example.job.common.util.AfterCommit;
import com.example.job.company.Company;
import com.example.job.company.CompanyRepository;
import com.example.job.dto.CreateJobRequest;
import com.example.job.dto.JobDto;
import com.example.job.dto.JobFacetsDto;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Service
public class JobService {

    private final JobRepository jobRepository;
    private final CompanyRepository companyRepository;
    private final RecommendationRefreshService recommendationRefreshService;
    private final EmployerJobCandidateRecommendationRepository employerJobCandidateRecommendationRepository;
    private final JobMatchingSummaryService jobMatchingSummaryService;
    private final JobSimilarJobRepository jobSimilarJobRepository;

    public JobService(
            JobRepository jobRepository,
            CompanyRepository companyRepository,
            RecommendationRefreshService recommendationRefreshService,
            EmployerJobCandidateRecommendationRepository employerJobCandidateRecommendationRepository,
            JobMatchingSummaryService jobMatchingSummaryService,
            JobSimilarJobRepository jobSimilarJobRepository) {
        this.jobRepository = jobRepository;
        this.companyRepository = companyRepository;
        this.recommendationRefreshService = recommendationRefreshService;
        this.employerJobCandidateRecommendationRepository = employerJobCandidateRecommendationRepository;
        this.jobMatchingSummaryService = jobMatchingSummaryService;
        this.jobSimilarJobRepository = jobSimilarJobRepository;
    }

    @Transactional(readOnly = true)
    public Page<JobDto> listPublished(
            String keyword,
            String location,
            Integer salaryMin,
            Integer salaryMax,
            String industry,
            String industryCategory,
            String industryMacro,
            String jobType,
            Pageable pageable) {
        String kw = keyword != null && !keyword.isBlank() ? keyword.trim() : null;
        String loc = location != null && !location.isBlank() ? location.trim() : null;
        String ind = industry != null && !industry.isBlank() ? industry.trim() : null;
        String ic = industryCategory != null && !industryCategory.isBlank() ? industryCategory.trim() : null;
        String im = industryMacro != null && !industryMacro.isBlank() ? industryMacro.trim() : null;
        String jt = jobType != null && !jobType.isBlank() ? jobType.trim() : null;
        return jobRepository
                .searchPublished(JobStatus.PUBLISHED, kw, loc, salaryMin, salaryMax, ind, ic, im, jt, pageable)
                .map(this::toDto);
    }

    @Transactional(readOnly = true)
    public java.util.List<JobDto> listHot(int size) {
        int n = Math.min(Math.max(size, 1), 50);
        return jobRepository
                .findByStatusOrderByClickCountDesc(JobStatus.PUBLISHED, PageRequest.of(0, n))
                .stream()
                .map(this::toDto)
                .toList();
    }

    @Transactional(readOnly = true)
    public JobFacetsDto facets() {
        var st = JobStatus.PUBLISHED;
        return new JobFacetsDto(
                jobRepository.findDistinctLocations(st),
                jobRepository.findDistinctIndustryCategories(st),
                jobRepository.findDistinctIndustryMacros(st),
                jobRepository.findDistinctJobTypes(st));
    }

    @Transactional
    public JobDto getPublic(Long id) {
        Job j = jobRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (j.getStatus() != JobStatus.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        jobRepository.incrementClickCount(id, JobStatus.PUBLISHED);
        j = jobRepository.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        return toDto(j);
    }

    @Transactional(readOnly = true)
    public JobDto getForEmployer(Long jobId, UserPrincipal principal) {
        Job j = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "no_company"));
        if (j.getCompany() == null || !j.getCompany().getId().equals(c.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return toDto(j);
    }

    @Transactional
    public JobDto create(UserPrincipal principal, CreateJobRequest req) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "employer_only");
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "create_company_first"));
        Job j = new Job();
        j.setTitle(req.title());
        j.setDescription(req.description());
        j.setSalaryMin(req.salaryMin());
        j.setSalaryMax(req.salaryMax());
        j.setLocation(req.location());
        j.setJobType(req.jobType());
        j.setIndustry(req.industry());
        j.setIndustryCategory(req.industryCategory());
        j.setCompany(c);
        j.setStatus(JobStatus.DRAFT);
        jobRepository.save(j);
        return toDto(j);
    }

    @Transactional
    public JobDto update(UserPrincipal principal, Long jobId, CreateJobRequest req) {
        Job j = loadOwnedJob(principal, jobId);
        j.setTitle(req.title());
        j.setDescription(req.description());
        j.setSalaryMin(req.salaryMin());
        j.setSalaryMax(req.salaryMax());
        j.setLocation(req.location());
        j.setJobType(req.jobType());
        j.setIndustry(req.industry());
        j.setIndustryCategory(req.industryCategory());
        jobRepository.save(j);
        employerJobCandidateRecommendationRepository.deleteByJobId(jobId);
        if (j.getStatus() == JobStatus.PUBLISHED) {
            Long id = j.getId();
            AfterCommit.runAsync(
                    () -> {
                        recommendationRefreshService.recomputeForJob(id);
                        jobMatchingSummaryService.scheduleRefreshForJob(id);
                    });
        }
        return toDto(j);
    }

    @Transactional
    public JobDto publish(UserPrincipal principal, Long jobId) {
        Job j = loadOwnedJob(principal, jobId);
        j.setStatus(JobStatus.PUBLISHED);
        j.setPublishedAt(Instant.now());
        jobRepository.save(j);
        employerJobCandidateRecommendationRepository.deleteByJobId(j.getId());
        Long publishedId = j.getId();
        AfterCommit.runAsync(() -> {
            recommendationRefreshService.recomputeForJob(publishedId);
            jobMatchingSummaryService.scheduleRefreshForJob(publishedId);
        });
        return toDto(j);
    }

    @Transactional(readOnly = true)
    public Page<JobDto> listMine(UserPrincipal principal, Pageable pageable) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "no_company"));
        return jobRepository.findByCompanyId(c.getId(), pageable).map(this::toDto);
    }

    @Transactional
    public JobDto close(UserPrincipal principal, Long jobId) {
        Job j = loadOwnedJob(principal, jobId);
        j.setStatus(JobStatus.CLOSED);
        jobRepository.save(j);
        employerJobCandidateRecommendationRepository.deleteByJobId(jobId);
        jobSimilarJobRepository.deleteBySourceJobId(jobId);
        jobSimilarJobRepository.deleteByTargetJobId(jobId);
        return toDto(j);
    }

    private Job loadOwnedJob(UserPrincipal principal, Long jobId) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "no_company"));
        Job j = jobRepository.findById(jobId).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (j.getCompany() == null || !j.getCompany().getId().equals(c.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return j;
    }

    public JobDto toDto(Job j) {
        String companyName;
        if (j.getCompanyDisplayName() != null && !j.getCompanyDisplayName().isBlank()) {
            companyName = j.getCompanyDisplayName().trim();
        } else {
            companyName = j.getCompany() != null ? j.getCompany().getName() : null;
        }
        Long companyId = j.getCompany() != null ? j.getCompany().getId() : null;
        return new JobDto(
                j.getId(),
                j.getTitle(),
                j.getDescription(),
                j.getStatus(),
                companyName,
                companyId,
                j.getSalaryMin(),
                j.getSalaryMax(),
                j.getLocation(),
                j.getJobType(),
                j.getIndustry(),
                j.getIndustryCategory(),
                j.getIndustryMacro(),
                j.getClickCount(),
                j.getPublishedAt(),
                j.getCreatedAt());
    }
}
