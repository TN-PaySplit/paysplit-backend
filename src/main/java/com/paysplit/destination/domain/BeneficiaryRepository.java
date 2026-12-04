package com.paysplit.destination.domain;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BeneficiaryRepository extends JpaRepository<BeneficiaryEntity, UUID> {

    List<BeneficiaryEntity> findAllByUserIdAndStatusNotOrderByCreatedAtDesc(
            UUID userId, BeneficiaryStatus excludedStatus);

    Optional<BeneficiaryEntity> findByIdAndUserIdAndStatusNot(
            UUID id, UUID userId, BeneficiaryStatus excludedStatus);

    boolean existsByUserIdAndBankCodeAndAccountNumberAndStatusNot(
            UUID userId, String bankCode, String accountNumber, BeneficiaryStatus excludedStatus);
}
