package com.paysplit.account.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalaryAccountRepository extends JpaRepository<SalaryAccountEntity, UUID> {

    Optional<SalaryAccountEntity> findByUserId(UUID userId);

    boolean existsByUserIdAndStatus(UUID userId, SalaryAccountStatus status);

    Optional<SalaryAccountEntity> findByAccountNumberAndStatus(
            String accountNumber, SalaryAccountStatus status);

    Optional<SalaryAccountEntity> findByProviderCustomerCodeAndStatus(
            String providerCustomerCode, SalaryAccountStatus status);

    List<SalaryAccountEntity> findAllByStatusAndExpectedSalaryDayIsNotNull(
            SalaryAccountStatus status);
}
