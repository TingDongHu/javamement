package com.example.job.admin;

import com.example.job.company.Company;
import com.example.job.job.Job;
import com.example.job.job.JobRepository;
import com.example.job.job.JobStatus;
import com.example.job.company.CompanyRepository;
import com.example.job.dto.JobSeedItem;
import com.example.job.user.User;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

@Service
public class JobSeedService {

    /** 仅用于脚本批量入库，不参与正常登录 */
    public static final String SEED_OWNER_EMAIL = "seed-bulk@jobs.local";

    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final JobRepository jobRepository;
    private final PasswordEncoder passwordEncoder;

    public JobSeedService(
            UserRepository userRepository,
            CompanyRepository companyRepository,
            JobRepository jobRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.companyRepository = companyRepository;
        this.jobRepository = jobRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public int importPublishedJobs(List<JobSeedItem> items) {
        Company company = resolveSeedCompany();
        int n = 0;
        for (JobSeedItem it : items) {
            Job j = new Job();
            j.setCompany(company);
            j.setTitle(it.title().trim());
            j.setDescription(it.description());
            j.setLocation(it.location());
            j.setJobType(it.jobType() != null ? it.jobType() : "FULL_TIME");
            j.setSalaryMin(it.salaryMin());
            j.setSalaryMax(it.salaryMax());
            j.setIndustry(it.industry());
            j.setIndustryCategory(
                    it.industryCategory() != null && !it.industryCategory().isBlank()
                            ? it.industryCategory().trim()
                            : deriveIndustryCategory(it.industry()));
            j.setClickCount(
                    it.clickCount() != null
                            ? Math.max(0L, it.clickCount())
                            : ThreadLocalRandom.current().nextLong(0, 10000));
            j.setStatus(JobStatus.PUBLISHED);
            j.setPublishedAt(Instant.now());
            jobRepository.save(j);
            n++;
        }
        return n;
    }

    /** 删除种子企业下的全部职位（用于重新生成前清空） */
    @Transactional
    public int deleteSeedCompanyJobs() {
        return companyRepository
                .findByOwner_Email(SEED_OWNER_EMAIL)
                .map(
                        c -> {
                            var list = jobRepository.findByCompany_Id(c.getId());
                            int n = list.size();
                            jobRepository.deleteAll(list);
                            return n;
                        })
                .orElse(0);
    }

    private Company resolveSeedCompany() {
        return companyRepository
                .findByOwner_Email(SEED_OWNER_EMAIL)
                .orElseGet(() -> {
                    User owner = userRepository
                            .findByEmail(SEED_OWNER_EMAIL)
                            .orElseGet(() -> {
                                User u = new User();
                                u.setEmail(SEED_OWNER_EMAIL);
                                u.setPasswordHash(
                                        passwordEncoder.encode("SeedBulk-Local-Only-NotForLogin"));
                                u.setDisplayName("批量职位种子账号");
                                u.setRole(UserRole.EMPLOYER);
                                u.setEnabled(true);
                                return userRepository.save(u);
                            });
                    if (owner.getRole() != UserRole.EMPLOYER) {
                        throw new ResponseStatusException(
                                HttpStatus.CONFLICT, "seed_email_conflict");
                    }
                    Company c = new Company();
                    c.setOwner(owner);
                    c.setName("多行业职位库（生成）");
                    c.setDescription("由 algorithm-python/scripts/generate_jobs.py 等脚本写入，用于演示搜索与推荐。");
                    c.setVerificationStatus("APPROVED");
                    return companyRepository.save(c);
                });
    }

    private static String deriveIndustryCategory(String industry) {
        if (industry == null || industry.isBlank()) {
            return "其他";
        }
        int i = industry.indexOf('/');
        return i > 0 ? industry.substring(0, i).trim() : industry.trim();
    }
}
