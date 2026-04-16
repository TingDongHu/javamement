package com.example.job.recommendation;

import com.example.job.dto.CandidateProfileDto;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import com.example.job.dto.UpsertCandidateProfileRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CandidateProfileService {

    private final CandidateProfileRepository candidateProfileRepository;
    private final UserRepository userRepository;

    public CandidateProfileService(
            CandidateProfileRepository candidateProfileRepository, UserRepository userRepository) {
        this.candidateProfileRepository = candidateProfileRepository;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public CandidateProfileDto getMine(UserPrincipal principal) {
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        return candidateProfileRepository
                .findById(principal.id())
                .map(
                        p -> new CandidateProfileDto(
                                p.getExpectedCity(),
                                p.getExpectedIndustry(),
                                p.getYearsExperience(),
                                p.getExpectedSalaryMin(),
                                p.getExpectedSalaryMax()))
                .orElse(new CandidateProfileDto(null, null, null, null, null));
    }

    @Transactional
    public CandidateProfileDto upsert(UserPrincipal principal, UpsertCandidateProfileRequest req) {
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        User u = userRepository.findById(principal.id()).orElseThrow();
        CandidateProfile p = candidateProfileRepository.findById(principal.id()).orElseGet(() -> {
            CandidateProfile cp = new CandidateProfile();
            cp.setUser(u);
            return cp;
        });
        p.setExpectedCity(req.expectedCity());
        p.setExpectedIndustry(req.expectedIndustry());
        p.setYearsExperience(req.yearsExperience());
        p.setExpectedSalaryMin(req.expectedSalaryMin());
        p.setExpectedSalaryMax(req.expectedSalaryMax());
        p.setUpdatedAt(java.time.Instant.now());
        candidateProfileRepository.save(p);
        return new CandidateProfileDto(
                p.getExpectedCity(),
                p.getExpectedIndustry(),
                p.getYearsExperience(),
                p.getExpectedSalaryMin(),
                p.getExpectedSalaryMax());
    }
}
