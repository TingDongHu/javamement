package com.example.job.company;

import com.example.job.dto.CompanyDto;
import com.example.job.dto.CreateCompanyRequest;
import com.example.job.user.UserPrincipal;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/companies")
@Tag(name = "Companies")
public class CompanyController {

    private final CompanyService companyService;

    public CompanyController(CompanyService companyService) {
        this.companyService = companyService;
    }

    @PostMapping
    public CompanyDto create(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody CreateCompanyRequest request) {
        return companyService.create(principal, request);
    }

    @GetMapping("/me")
    public CompanyDto mine(@AuthenticationPrincipal UserPrincipal principal) {
        return companyService.mine(principal);
    }

    @PutMapping("/me")
    public CompanyDto update(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody CreateCompanyRequest request) {
        return companyService.update(principal, request);
    }
}
