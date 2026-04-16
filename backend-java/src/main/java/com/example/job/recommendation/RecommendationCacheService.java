package com.example.job.recommendation;

import com.example.job.dto.RecommendJobCardDto;
import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.job.JobSimilarJobRepository;
import com.example.job.job.JobStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RecommendationCacheService {

    private final JobRepository jobRepository;
    private final JobSimilarJobRepository jobSimilarJobRepository;
    private final CandidateJobRecommendationRepository candidateJobRecommendationRepository;

    public RecommendationCacheService(
            JobRepository jobRepository,
            JobSimilarJobRepository jobSimilarJobRepository,
            CandidateJobRecommendationRepository candidateJobRecommendationRepository) {
        this.jobRepository = jobRepository;
        this.jobSimilarJobRepository = jobSimilarJobRepository;
        this.candidateJobRecommendationRepository = candidateJobRecommendationRepository;
    }

    @Transactional(readOnly = true)
    public List<RecommendJobCardDto> listSimilarJobs(Long sourceJobId, int top) {
        int n = Math.min(Math.max(top, 1), 50);
        Job job = jobRepository.findById(sourceJobId).orElse(null);
        if (job == null || job.getStatus() != JobStatus.PUBLISHED) {
            return List.of();
        }
        return jobSimilarJobRepository.findSimilarCardDtos(
                sourceJobId, JobStatus.PUBLISHED, PageRequest.of(0, n));
    }

    @Transactional(readOnly = true)
    public List<RecommendJobCardDto> listRecommendationsForUser(Long userId, int top) {
        int n = Math.min(Math.max(top, 1), 50);
        return candidateJobRecommendationRepository.findCardDtosForUser(
                userId, JobStatus.PUBLISHED, PageRequest.of(0, n));
    }
}
