package com.paysplit.auth.domain;

import com.paysplit.kyc.domain.VerificationStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<UserEntity, UUID> {

    Optional<UserEntity> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    long countByRole(UserRole role);

    long countByRoleAndKycStatus(UserRole role, VerificationStatus kycStatus);

    long countByRoleAndKycStatusIn(UserRole role, Collection<VerificationStatus> statuses);

    List<UserEntity> findAllByRoleOrderByCreatedAtDesc(UserRole role);
}
