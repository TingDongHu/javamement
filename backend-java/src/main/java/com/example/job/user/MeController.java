package com.example.job.user;

import com.example.job.auth.AuthService;
import com.example.job.dto.RecommendJobCardDto;
import com.example.job.dto.UserProfileDto;
import com.example.job.recommendation.RecommendationCacheService;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Me")
public class MeController {

    private final AuthService authService;
    private final RecommendationCacheService recommendationCacheService;

    public MeController(AuthService authService, RecommendationCacheService recommendationCacheService) {
        this.authService = authService;
        this.recommendationCacheService = recommendationCacheService;
    }

    @GetMapping("/me")
    public UserProfileDto me(@AuthenticationPrincipal UserPrincipal principal) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        return authService.profile(principal);
    }

    @GetMapping("/me/recommendations")
    public List<RecommendJobCardDto> myRecommendations(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "10") int top) {
        if (principal == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        if (principal.role() != UserRole.CANDIDATE) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "candidate_only");
        }
        return recommendationCacheService.listRecommendationsForUser(principal.id(), top);
    }
}
