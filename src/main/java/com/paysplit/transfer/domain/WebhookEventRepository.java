package com.paysplit.transfer.domain;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEventRepository extends JpaRepository<WebhookEventEntity, UUID> {

    boolean existsByProviderAndProviderEventId(String provider, String providerEventId);

    Optional<WebhookEventEntity> findByProviderAndProviderEventId(
            String provider, String providerEventId);

    Page<WebhookEventEntity> findAllByOrderByReceivedAtDesc(Pageable pageable);

    long countByStatus(String status);
}
