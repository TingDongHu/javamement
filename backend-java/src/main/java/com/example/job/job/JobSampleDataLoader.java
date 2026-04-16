package com.example.job.job;

import com.example.job.company.Company;
import com.example.job.company.CompanyRepository;
import com.example.job.user.User;
import com.example.job.user.UserRepository;
import com.example.job.user.UserRole;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
public class JobSampleDataLoader implements CommandLineRunner {

    private final UserRepository userRepository;
    private final CompanyRepository companyRepository;
    private final JobRepository jobRepository;
    private final PasswordEncoder passwordEncoder;

    public JobSampleDataLoader(
            UserRepository userRepository,
            CompanyRepository companyRepository,
            JobRepository jobRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.companyRepository = companyRepository;
        this.jobRepository = jobRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public void run(String... args) {
        if (userRepository.count() > 0) {
            return;
        }

        User employer = new User();
        employer.setEmail("employer@demo.local");
        employer.setPasswordHash(passwordEncoder.encode("Demo123456"));
        employer.setDisplayName("Demo HR");
        employer.setRole(UserRole.EMPLOYER);
        userRepository.save(employer);

        Company company = new Company();
        company.setName("示例科技有限公司");
        company.setDescription("演示用企业，生产环境请删除演示账号。");
        company.setOwner(employer);
        company.setVerificationStatus("APPROVED");
        companyRepository.save(company);

        User candidate = new User();
        candidate.setEmail("candidate@demo.local");
        candidate.setPasswordHash(passwordEncoder.encode("Demo123456"));
        candidate.setDisplayName("Demo 候选人");
        candidate.setRole(UserRole.CANDIDATE);
        userRepository.save(candidate);

        createJob(
                company,
                "高级 Java 后端工程师",
                "Spring Boot、微服务、PostgreSQL、Kafka。5 年以上经验。",
                "上海",
                "FULL_TIME",
                30,
                50);
        createJob(
                company,
                "数据工程师",
                "Python、Spark、数据仓库、ETL。熟悉实时计算优先。",
                "北京",
                "FULL_TIME",
                25,
                45);
        createJob(
                company,
                "前端开发工程师",
                "Vue、TypeScript、性能优化。3 年以上。",
                "杭州",
                "FULL_TIME",
                20,
                40);
    }

    private void createJob(
            Company company,
            String title,
            String description,
            String location,
            String jobType,
            int salaryMinK,
            int salaryMaxK) {
        Job j = new Job();
        j.setCompany(company);
        j.setTitle(title);
        j.setDescription(description);
        j.setLocation(location);
        j.setJobType(jobType);
        j.setSalaryMin(salaryMinK * 1000);
        j.setSalaryMax(salaryMaxK * 1000);
        j.setStatus(JobStatus.PUBLISHED);
        j.setPublishedAt(Instant.now());
        jobRepository.save(j);
    }
}
