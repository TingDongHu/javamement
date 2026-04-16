package com.example.job.resume;

import com.example.job.recommendation.RecommendationRefreshService;
import com.example.job.common.util.AfterCommit;
import com.example.job.dto.ResumeDto;
import com.example.job.dto.UpsertResumeRequest;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

@Service
public class ResumeService {

    private final ResumeRepository resumeRepository;
    private final UserRepository userRepository;
    private final RecommendationRefreshService recommendationRefreshService;

    @Value("${app.upload.dir:${user.home}/.job-uploads}")
    private String uploadDir;

    public ResumeService(
            ResumeRepository resumeRepository,
            UserRepository userRepository,
            RecommendationRefreshService recommendationRefreshService) {
        this.resumeRepository = resumeRepository;
        this.userRepository = userRepository;
        this.recommendationRefreshService = recommendationRefreshService;
    }

    @Transactional(readOnly = true)
    public ResumeDto getMine(UserPrincipal principal) {
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        userRepository.findById(principal.id()).orElseThrow();
        return resumeRepository
                .findByUser_Id(principal.id())
                .map(this::toDto)
                .orElse(new ResumeDto(null, null, null, null, null, null, false));
    }

    @Transactional
    public ResumeDto upsert(UserPrincipal principal, UpsertResumeRequest req) {
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        User u = userRepository.findById(principal.id()).orElseThrow();
        Resume r = resumeRepository.findByUser_Id(principal.id()).orElseGet(() -> {
            Resume nr = new Resume();
            nr.setUser(u);
            return nr;
        });
        r.setTitle(req.title());
        r.setSummaryText(req.summaryText());
        r.setFullText(req.fullText());
        r.setUpdatedAt(java.time.Instant.now());
        resumeRepository.save(r);
        Long uid = principal.id();
        AfterCommit.runAsync(() -> recommendationRefreshService.recomputeForUser(uid));
        return toDto(r);
    }

    @Transactional
    public ResumeDto uploadFile(UserPrincipal principal, MultipartFile file) {
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file required");
        }
        if (file.getSize() > 5 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "file_too_large");
        }
        String ct = file.getContentType() != null ? file.getContentType() : "application/octet-stream";
        User u = userRepository.findById(principal.id()).orElseThrow();
        Resume r = resumeRepository.findByUser_Id(principal.id()).orElseGet(() -> {
            Resume nr = new Resume();
            nr.setUser(u);
            return nr;
        });
        String safeName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "resume";
        String key = "u" + principal.id() + "/" + UUID.randomUUID() + "_" + safeName.replaceAll("[^a-zA-Z0-9._-]", "_");
        Path base = Paths.get(uploadDir).resolve("resumes");
        try {
            Files.createDirectories(base);
            Path dest = base.resolve(key);
            Files.createDirectories(dest.getParent());
            file.transferTo(dest.toFile());
            r.setFileStorageKey(key);
            r.setMimeType(ct);
            if (ct.startsWith("text/plain")) {
                r.setFullText(Files.readString(dest, StandardCharsets.UTF_8));
                r.setParsedText(null);
            } else {
                r.setParsedText(null);
            }
            r.setUpdatedAt(java.time.Instant.now());
            resumeRepository.save(r);
            Long uid = principal.id();
            AfterCommit.runAsync(() -> recommendationRefreshService.recomputeForUser(uid));
            return toDto(r);
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "upload_failed");
        }
    }

    private ResumeDto toDto(Resume r) {
        boolean hasFile = r.getFileStorageKey() != null && !r.getFileStorageKey().isBlank();
        return new ResumeDto(
                r.getId(),
                r.getTitle(),
                r.getSummaryText(),
                r.getFullText(),
                r.getFileStorageKey(),
                r.getMimeType(),
                hasFile);
    }
}
