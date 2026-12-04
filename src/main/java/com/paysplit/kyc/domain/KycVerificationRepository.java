package com.paysplit.kyc.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface KycVerificationRepository extends JpaRepository<KycVerificationEntity, UUID> {

    Optional<KycVerificationEntity> findTopByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<KycVerificationEntity> findByProviderReference(String providerReference);
}
