package com.example.job.company;

import com.example.job.dto.CompanyDto;
import com.example.job.dto.CreateCompanyRequest;
import com.example.job.user.User;
import com.example.job.user.UserPrincipal;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class CompanyService {

    private final CompanyRepository companyRepository;
    private final UserRepository userRepository;

    public CompanyService(CompanyRepository companyRepository, UserRepository userRepository) {
        this.companyRepository = companyRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public CompanyDto create(UserPrincipal principal, CreateCompanyRequest req) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "employer_only");
        }
        if (companyRepository.findByOwner_Id(principal.id()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "company_exists");
        }
        User owner = userRepository.findById(principal.id()).orElseThrow();
        Company c = new Company();
        c.setName(req.name());
        c.setDescription(req.description());
        c.setOwner(owner);
        c.setVerificationStatus("PENDING");
        companyRepository.save(c);
        return toDto(c);
    }

    @Transactional(readOnly = true)
    public CompanyDto mine(UserPrincipal principal) {
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no_company"));
        return toDto(c);
    }

    @Transactional
    public CompanyDto update(UserPrincipal principal, CreateCompanyRequest req) {
        if (principal.role() != UserRole.EMPLOYER) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "employer_only");
        }
        Company c = companyRepository
                .findByOwner_Id(principal.id())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "no_company"));
        c.setName(req.name());
        c.setDescription(req.description());
        companyRepository.save(c);
        return toDto(c);
    }

    private CompanyDto toDto(Company c) {
        return new CompanyDto(c.getId(), c.getName(), c.getDescription(), c.getVerificationStatus());
    }
}
