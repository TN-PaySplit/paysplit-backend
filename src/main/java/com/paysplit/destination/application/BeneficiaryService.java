package com.paysplit.destination.application;

import com.paysplit.audit.AuditLogService;
import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.api.DestinationDtos.BeneficiaryResponse;
import com.paysplit.destination.api.DestinationDtos.CreateBeneficiaryRequest;
import com.paysplit.destination.api.DestinationDtos.ResolveBankAccountResponse;
import com.paysplit.destination.api.DestinationDtos.UpdateBeneficiaryRequest;
import com.paysplit.destination.domain.BeneficiaryEntity;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.BeneficiaryStatus;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BeneficiaryService {

    private final BeneficiaryRepository beneficiaryRepository;
    private final BankDirectoryService bankDirectoryService;
    private final AuditLogService auditLogService;

    public BeneficiaryService(
            BeneficiaryRepository beneficiaryRepository,
            BankDirectoryService bankDirectoryService,
            AuditLogService auditLogService) {
        this.beneficiaryRepository = beneficiaryRepository;
        this.bankDirectoryService = bankDirectoryService;
        this.auditLogService = auditLogService;
    }

    @Transactional(readOnly = true)
    public List<BeneficiaryResponse> listBeneficiaries(UUID userId) {
        return beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(
                        userId, BeneficiaryStatus.DELETED)
                .stream()
                .map(entity -> toResponse(entity, false))
                .toList();
    }

    @Transactional
    public BeneficiaryResponse createBeneficiary(
            UUID userId,
            CreateBeneficiaryRequest request,
            String ipAddress,
            String userAgent) {
        String cleanBankCode = request.bankCode().trim();
        String cleanAccountNumber = request.accountNumber().trim();

        if (beneficiaryRepository.existsByUserIdAndBankCodeAndAccountNumberAndStatusNot(
                userId, cleanBankCode, cleanAccountNumber, BeneficiaryStatus.DELETED)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "BENEFICIARY_EXISTS",
                    "This bank account is already saved as a beneficiary");
        }

        ResolveBankAccountResponse resolved = bankDirectoryService.resolveBankAccount(
                cleanBankCode, cleanAccountNumber);

        String cleanCategory = request.category().trim();
        String cleanNarration = request.narration() == null ? null : request.narration().trim();

        BeneficiaryEntity entity = beneficiaryRepository.save(
                new BeneficiaryEntity(
                        userId,
                        resolved.bankCode(),
                        resolved.bankName(),
                        resolved.accountNumber(),
                        resolved.accountName(),
                        cleanCategory,
                        (cleanNarration == null || cleanNarration.isEmpty()) ? null : cleanNarration,
                        null));

        auditLogService.record(
                userId,
                "CUSTOMER",
                "BENEFICIARY_CREATED",
                "BENEFICIARY",
                entity.getId().toString(),
                Map.of(
                        "bankCode", entity.getBankCode(),
                        "maskedAccountNumber",
                                MaskingUtils.maskIdentifier(entity.getAccountNumber())),
                ipAddress,
                userAgent);

        return toResponse(entity, true);
    }

    @Transactional(readOnly = true)
    public BeneficiaryResponse getBeneficiary(UUID userId, UUID beneficiaryId) {
        BeneficiaryEntity entity = findOwnedBeneficiary(userId, beneficiaryId);
        return toResponse(entity, true);
    }

    @Transactional
    public BeneficiaryResponse updateBeneficiary(
            UUID userId,
            UUID beneficiaryId,
            UpdateBeneficiaryRequest request,
            String ipAddress,
            String userAgent) {
        BeneficiaryEntity entity = findOwnedBeneficiary(userId, beneficiaryId);
        if (request.status() == BeneficiaryStatus.DELETED) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BENEFICIARY_STATUS",
                    "Use the delete endpoint to remove a beneficiary");
        }
        String category = request.category() == null ? null : request.category().trim();
        String narration = request.narration() == null ? null : request.narration().trim();

        entity.updateDetails(
                (category == null || category.isEmpty()) ? null : category,
                (narration == null || narration.isEmpty()) ? null : narration,
                request.status());
        beneficiaryRepository.save(entity);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "BENEFICIARY_UPDATED",
                "BENEFICIARY",
                entity.getId().toString(),
                Map.of("status", entity.getStatus().name()),
                ipAddress,
                userAgent);

        return toResponse(entity, true);
    }

    @Transactional
    public void deleteBeneficiary(
            UUID userId, UUID beneficiaryId, String ipAddress, String userAgent) {
        BeneficiaryEntity entity = findOwnedBeneficiary(userId, beneficiaryId);
        entity.markDeleted();
        beneficiaryRepository.save(entity);

        auditLogService.record(
                userId,
                "CUSTOMER",
                "BENEFICIARY_DELETED",
                "BENEFICIARY",
                entity.getId().toString(),
                Map.of("bankCode", entity.getBankCode()),
                ipAddress,
                userAgent);
    }

    private BeneficiaryEntity findOwnedBeneficiary(UUID userId, UUID beneficiaryId) {
        return beneficiaryRepository
                .findByIdAndUserIdAndStatusNot(
                        beneficiaryId, userId, BeneficiaryStatus.DELETED)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "BENEFICIARY_NOT_FOUND",
                        "Beneficiary not found"));
    }

    private static BeneficiaryResponse toResponse(
            BeneficiaryEntity entity, boolean includeRawAccountNumber) {
        return new BeneficiaryResponse(
                entity.getId(),
                entity.getBankCode(),
                entity.getBankName(),
                MaskingUtils.maskIdentifier(entity.getAccountNumber()),
                includeRawAccountNumber ? entity.getAccountNumber() : null,
                entity.getAccountName(),
                entity.getCategory(),
                entity.getNarration(),
                entity.getStatus(),
                entity.getCreatedAt());
    }
}
