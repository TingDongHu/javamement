package com.example.job.company;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CompanyRepository extends JpaRepository<Company, Long> {
    Optional<Company> findByOwner_Id(Long ownerId);

    Optional<Company> findByOwner_Email(String ownerEmail);
}
