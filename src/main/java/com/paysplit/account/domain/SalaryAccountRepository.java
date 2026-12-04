package com.paysplit.account.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalaryAccountRepository extends JpaRepository<SalaryAccountEntity, UUID> {

    Optional<SalaryAccountEntity> findByUserId(UUID userId);

    boolean existsByUserIdAndStatus(UUID userId, SalaryAccountStatus status);
}
