package com.paysplit.admin.application;

import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.account.domain.TransferStatus;
import com.paysplit.admin.api.AdminDtos.AdminAuditLogItemDto;
import com.paysplit.admin.api.AdminDtos.AdminAuditLogPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminBeneficiarySummaryDto;
import com.paysplit.admin.api.AdminDtos.AdminKycDetailDto;
import com.paysplit.admin.api.AdminDtos.AdminKycReviewRequest;
import com.paysplit.admin.api.AdminDtos.AdminOverviewResponse;
import com.paysplit.admin.api.AdminDtos.AdminRecentSalaryPaymentDto;
import com.paysplit.admin.api.AdminDtos.AdminRecentUserDto;
import com.paysplit.admin.api.AdminDtos.AdminSalaryAccountDetailDto;
import com.paysplit.admin.api.AdminDtos.AdminSplitRuleSummaryDto;
import com.paysplit.admin.api.AdminDtos.AdminSystemStatusResponse;
import com.paysplit.admin.api.AdminDtos.AdminTestPayInDto;
import com.paysplit.admin.api.AdminDtos.AdminTestPayInPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminTransactionItemDto;
import com.paysplit.admin.api.AdminDtos.AdminTransactionsPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminUserDepositDto;
import com.paysplit.admin.api.AdminDtos.AdminUserDetailResponse;
import com.paysplit.admin.api.AdminDtos.AdminUserExecutionDto;
import com.paysplit.admin.api.AdminDtos.AdminUserRowDto;
import com.paysplit.admin.api.AdminDtos.AdminUsersPageResponse;
import com.paysplit.admin.api.AdminDtos.AdminWalletSummaryDto;
import com.paysplit.admin.api.AdminDtos.AdminWebhookSummaryDto;
import com.paysplit.admin.api.AdminDtos.SimulateSalaryPayInRequest;
import com.paysplit.admin.api.AdminDtos.UpdateUserStatusRequest;
import com.paysplit.admin.domain.AdminTestPayInEntity;
import com.paysplit.admin.domain.AdminTestPayInRepository;
import com.paysplit.audit.AuditLogEntity;
import com.paysplit.audit.AuditLogRepository;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.RefreshTokenRepository;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.config.AppProperties;
import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.BeneficiaryStatus;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.integration.brevo.BrevoEmailAdapter;
import com.paysplit.integration.dojah.DojahProperties;
import com.paysplit.integration.paystack.PaystackProperties;
import com.paysplit.integration.resend.ResendProperties;
import com.paysplit.kyc.domain.KycVerificationEntity;
import com.paysplit.kyc.domain.KycVerificationRepository;
import com.paysplit.kyc.domain.VerificationStatus;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.domain.LedgerAccountEntity;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.ledger.domain.LedgerAccountType;
import com.paysplit.ledger.domain.LedgerDirection;
import com.paysplit.ledger.domain.LedgerEntryEntity;
import com.paysplit.ledger.domain.LedgerEntryRepository;
import com.paysplit.ledger.domain.LedgerTransactionEntity;
import com.paysplit.ledger.domain.LedgerTransactionRepository;
import com.paysplit.ledger.domain.LedgerTransactionType;
import com.paysplit.notification.application.NotificationService;
import com.paysplit.split.application.SalaryDepositService;
import com.paysplit.split.application.SplitExecutionService;
import com.paysplit.split.domain.SalaryDepositEntity;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitExecutionEntity;
import com.paysplit.split.domain.SplitExecutionRepository;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.split.domain.SplitRuleStatus;
import com.paysplit.transfer.domain.ExternalTransferEntity;
import com.paysplit.transfer.domain.ExternalTransferRepository;
import com.paysplit.transfer.domain.WebhookEventEntity;
import com.paysplit.transfer.domain.WebhookEventRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminOperationsService {

    private static final EnumSet<VerificationStatus> PENDING_KYC_STATUSES = EnumSet.of(
            VerificationStatus.PENDING_REVIEW,
            VerificationStatus.ACTION_REQUIRED,
            VerificationStatus.IN_PROGRESS);

    private static final EnumSet<TransferStatus> ATTENTION_TRANSFER_STATUSES = EnumSet.of(
            TransferStatus.PENDING,
            TransferStatus.RETRYING,
            TransferStatus.FAILED);

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final KycVerificationRepository kycRepository;
    private final SalaryAccountRepository salaryAccountRepository;
    private final SalaryAccountService salaryAccountService;
    private final WalletRepository walletRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final SplitRuleRepository splitRuleRepository;
    private final SalaryDepositRepository salaryDepositRepository;
    private final SplitExecutionRepository splitExecutionRepository;
    private final SalaryDepositService salaryDepositService;
    private final SplitExecutionService splitExecutionService;
    private final LedgerAccountRepository ledgerAccountRepository;
    private final LedgerTransactionRepository ledgerTransactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final LedgerService ledgerService;
    private final ExternalTransferRepository externalTransferRepository;
    private final WebhookEventRepository webhookEventRepository;
    private final AdminTestPayInRepository adminTestPayInRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuditLogService auditLogService;
    private final PaystackProperties paystackProperties;
    private final DojahProperties dojahProperties;
    private final ResendProperties resendProperties;
    private final AppProperties appProperties;
    private BrevoEmailAdapter brevoEmailAdapter;
    private NotificationService notificationService;

    @SuppressWarnings("checkstyle:ParameterNumber")
    public AdminOperationsService(
            UserRepository userRepository,
            RefreshTokenRepository refreshTokenRepository,
            KycVerificationRepository kycRepository,
            SalaryAccountRepository salaryAccountRepository,
            SalaryAccountService salaryAccountService,
            WalletRepository walletRepository,
            BeneficiaryRepository beneficiaryRepository,
            SplitRuleRepository splitRuleRepository,
            SalaryDepositRepository salaryDepositRepository,
            SplitExecutionRepository splitExecutionRepository,
            SalaryDepositService salaryDepositService,
            SplitExecutionService splitExecutionService,
            LedgerAccountRepository ledgerAccountRepository,
            LedgerTransactionRepository ledgerTransactionRepository,
            LedgerEntryRepository ledgerEntryRepository,
            LedgerService ledgerService,
            ExternalTransferRepository externalTransferRepository,
            WebhookEventRepository webhookEventRepository,
            AdminTestPayInRepository adminTestPayInRepository,
            AuditLogRepository auditLogRepository,
            AuditLogService auditLogService,
            PaystackProperties paystackProperties,
            DojahProperties dojahProperties,
            ResendProperties resendProperties,
            AppProperties appProperties) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.kycRepository = kycRepository;
        this.salaryAccountRepository = salaryAccountRepository;
        this.salaryAccountService = salaryAccountService;
        this.walletRepository = walletRepository;
        this.beneficiaryRepository = beneficiaryRepository;
        this.splitRuleRepository = splitRuleRepository;
        this.salaryDepositRepository = salaryDepositRepository;
        this.splitExecutionRepository = splitExecutionRepository;
        this.salaryDepositService = salaryDepositService;
        this.splitExecutionService = splitExecutionService;
        this.ledgerAccountRepository = ledgerAccountRepository;
        this.ledgerTransactionRepository = ledgerTransactionRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.ledgerService = ledgerService;
        this.externalTransferRepository = externalTransferRepository;
        this.webhookEventRepository = webhookEventRepository;
        this.adminTestPayInRepository = adminTestPayInRepository;
        this.auditLogRepository = auditLogRepository;
        this.auditLogService = auditLogService;
        this.paystackProperties = paystackProperties;
        this.dojahProperties = dojahProperties;
        this.resendProperties = resendProperties;
        this.appProperties = appProperties;
    }

    @Autowired(required = false)
    public void setNotificationService(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    @Autowired(required = false)
    public void setBrevoEmailAdapter(BrevoEmailAdapter brevoEmailAdapter) {
        this.brevoEmailAdapter = brevoEmailAdapter;
    }

    @Transactional(readOnly = true)
    public AdminOverviewResponse getOverview() {
        long totalUsers = userRepository.countByRole(UserRole.CUSTOMER);
        long verifiedUsers = userRepository.countByRoleAndKycStatus(
                UserRole.CUSTOMER, VerificationStatus.APPROVED);
        int verificationRate = totalUsers == 0L
                ? 0
                : (int) Math.round((verifiedUsers * 100.0) / totalUsers);
        long pendingVerification = userRepository.countByRoleAndKycStatusIn(
                UserRole.CUSTOMER, PENDING_KYC_STATUSES);

        long totalSalaryPaidMinor = salaryDepositRepository.sumAllAmountMinor();
        long paidUsersCount = salaryDepositRepository.countDistinctUsersWithDeposits();
        long attentionTransfers = externalTransferRepository.countByStatusIn(ATTENTION_TRANSFER_STATUSES);
        long failedWebhooks = webhookEventRepository.countByStatus("FAILED");

        List<UserEntity> customers = userRepository.findAllByRoleOrderByCreatedAtDesc(UserRole.CUSTOMER);
        Map<UUID, UserEntity> customerById = customers.stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        Map<UUID, SalaryAccountEntity> accountByUserId = salaryAccountRepository.findAll().stream()
                .collect(Collectors.toMap(
                        SalaryAccountEntity::getUserId, Function.identity(), (a, b) -> a));

        List<AdminRecentUserDto> recentUsers = customers.stream()
                .limit(7)
                .map(user -> new AdminRecentUserDto(
                        user.getId(),
                        user.getFirstName(),
                        user.getLastName(),
                        user.getEmail(),
                        user.getKycStatus().name(),
                        user.isActive(),
                        accountByUserId.containsKey(user.getId()),
                        user.getCreatedAt()))
                .toList();

        List<SalaryDepositEntity> recentDepositEntities = salaryDepositRepository
                .findAllByOrderByReceivedAtDesc()
                .stream()
                .limit(7)
                .toList();

        Map<UUID, String> execStatusByDepositId = new HashMap<>();
        if (!recentDepositEntities.isEmpty()) {
            List<UUID> depIds = recentDepositEntities.stream().map(SalaryDepositEntity::getId).toList();
            for (SplitExecutionEntity exec : splitExecutionRepository.findAllBySalaryDepositIdIn(depIds)) {
                execStatusByDepositId.putIfAbsent(exec.getSalaryDepositId(), exec.getStatus().name());
            }
        }

        List<AdminRecentSalaryPaymentDto> recentPayments = recentDepositEntities.stream()
                .map(dep -> {
                    UserEntity user = customerById.get(dep.getUserId());
                    String name = user != null
                            ? user.getFirstName() + " " + user.getLastName()
                            : "Customer";
                    String email = user != null ? user.getEmail() : "";
                    String payId = "pay-sal-" + dep.getId().toString().substring(0, 4);
                    String status = execStatusByDepositId.getOrDefault(
                            dep.getId(), dep.getStatus().name());
                    return new AdminRecentSalaryPaymentDto(
                            dep.getId(),
                            dep.getUserId(),
                            name,
                            email,
                            payId,
                            dep.getProviderReference(),
                            dep.getAmountMinor(),
                            dep.getCurrencyCode(),
                            status,
                            dep.getReceivedAt());
                })
                .toList();

        return new AdminOverviewResponse(
                totalUsers,
                verifiedUsers,
                verificationRate,
                pendingVerification,
                totalSalaryPaidMinor,
                paidUsersCount,
                attentionTransfers,
                failedWebhooks,
                recentUsers,
                recentPayments);
    }

    @Transactional(readOnly = true)
    public AdminUsersPageResponse listUsers(
            String search, String kycStatus, String accountStatus, int page, int size) {
        int boundedPage = Math.max(page, 0);
        int boundedSize = Math.min(Math.max(size, 1), 50);

        String cleanSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String cleanKyc = kycStatus == null ? "ALL" : kycStatus.trim().toUpperCase(Locale.ROOT);
        String cleanAccount = accountStatus == null ? "ALL" : accountStatus.trim().toUpperCase(Locale.ROOT);

        Map<UUID, SalaryAccountEntity> accountByUserId = salaryAccountRepository.findAll().stream()
                .collect(Collectors.toMap(
                        SalaryAccountEntity::getUserId, Function.identity(), (a, b) -> a));

        List<UserEntity> filtered = userRepository.findAllByRoleOrderByCreatedAtDesc(UserRole.CUSTOMER)
                .stream()
                .filter(user -> {
                    if (!"ALL".equals(cleanKyc) && !user.getKycStatus().name().equals(cleanKyc)) {
                        return false;
                    }
                    if ("ACTIVE".equals(cleanAccount) && !user.isActive()) {
                        return false;
                    }
                    if ("SUSPENDED".equals(cleanAccount) && user.isActive()) {
                        return false;
                    }
                    if (!cleanSearch.isEmpty()) {
                        String fullName = (user.getFirstName() + " " + user.getLastName())
                                .toLowerCase(Locale.ROOT);
                        String email = user.getEmail().toLowerCase(Locale.ROOT);
                        return fullName.contains(cleanSearch) || email.contains(cleanSearch);
                    }
                    return true;
                })
                .toList();

        int totalElements = filtered.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / boundedSize);
        int fromIdx = Math.min(boundedPage * boundedSize, totalElements);
        int toIdx = Math.min(fromIdx + boundedSize, totalElements);

        List<AdminUserRowDto> pageItems = filtered.subList(fromIdx, toIdx).stream()
                .map(user -> toUserRow(user, accountByUserId.get(user.getId())))
                .toList();

        return new AdminUsersPageResponse(
                pageItems, boundedPage, boundedSize, totalElements, totalPages);
    }

    @Transactional(readOnly = true)
    public AdminUserDetailResponse getUserDetail(UUID userId) {
        UserEntity user = findCustomerOrThrow(userId);

        AdminKycDetailDto latestKyc = kycRepository.findTopByUserIdOrderByCreatedAtDesc(userId)
                .map(kyc -> new AdminKycDetailDto(
                        kyc.getId(),
                        kyc.getStatus().name(),
                        kyc.getRegionCode(),
                        kyc.getProviderName(),
                        kyc.getIdType(),
                        kyc.getIdMasked(),
                        kyc.isLivenessPassed(),
                        kyc.getFailureReason(),
                        kyc.getVerifiedAt(),
                        kyc.getCreatedAt()))
                .orElse(null);

        SalaryAccountEntity salaryEntity = salaryAccountRepository.findByUserId(userId).orElse(null);
        AdminSalaryAccountDetailDto salaryDetail = null;
        if (salaryEntity != null) {
            long salaryBalance = ledgerAccountRepository
                    .findByUserIdAndAccountTypeAndCurrencyCode(
                            userId, LedgerAccountType.USER_SALARY, salaryEntity.getCurrencyCode())
                    .map(LedgerAccountEntity::getId)
                    .map(ledgerService::deriveBalanceMinor)
                    .orElse(0L);
            salaryDetail = new AdminSalaryAccountDetailDto(
                    salaryEntity.getId(),
                    salaryEntity.getProviderName(),
                    salaryEntity.getBankName(),
                    salaryEntity.getAccountNumber(),
                    salaryEntity.getAccountName(),
                    salaryEntity.getCurrencyCode(),
                    salaryEntity.getStatus().name(),
                    salaryEntity.getEmployerName(),
                    salaryEntity.getExpectedSalaryMinor(),
                    salaryEntity.getExpectedSalaryDay() != null
                            ? salaryEntity.getExpectedSalaryDay().intValue()
                            : null,
                    salaryBalance,
                    salaryEntity.getProvisionedAt());
        }

        List<WalletEntity> wallets = walletRepository
                .findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(userId);
        Map<UUID, Long> walletBalances = new HashMap<>();
        if (!wallets.isEmpty()) {
            List<UUID> ledgerAccountIds = wallets.stream()
                    .map(WalletEntity::getLedgerAccountId)
                    .toList();
            for (var proj : ledgerEntryRepository.deriveBalancesByAccountIds(ledgerAccountIds)) {
                walletBalances.put(proj.getAccountId(), proj.getBalanceMinor());
            }
        }
        List<AdminWalletSummaryDto> walletDtos = wallets.stream()
                .map(w -> new AdminWalletSummaryDto(
                        w.getId(),
                        w.getName(),
                        w.getCategory().name(),
                        walletBalances.getOrDefault(w.getLedgerAccountId(), 0L),
                        w.getTargetAmountMinor(),
                        w.getCreatedAt()))
                .toList();

        List<AdminBeneficiarySummaryDto> beneficiaryDtos = beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(userId, BeneficiaryStatus.DELETED)
                .stream()
                .map(b -> new AdminBeneficiarySummaryDto(
                        b.getId(),
                        b.getAccountName(),
                        b.getBankName(),
                        MaskingUtils.maskIdentifier(b.getAccountNumber()),
                        b.getCategory(),
                        b.getStatus().name(),
                        b.getCreatedAt()))
                .toList();

        List<AdminSplitRuleSummaryDto> ruleDtos = splitRuleRepository
                .findAllByUserIdAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(userId)
                .stream()
                .map(r -> new AdminSplitRuleSummaryDto(
                        r.getId(),
                        r.getName(),
                        r.getDestinationType().name(),
                        r.getAllocationType().name(),
                        r.getFixedAmountMinor(),
                        r.getPercentageBps(),
                        r.getPriority().intValue(),
                        r.getStatus().name()))
                .toList();

        List<AdminUserDepositDto> depositDtos = salaryDepositRepository
                .findAllByUserIdOrderByReceivedAtDesc(userId)
                .stream()
                .limit(10)
                .map(d -> new AdminUserDepositDto(
                        d.getId(),
                        d.getProviderName(),
                        d.getProviderReference(),
                        d.getSenderName(),
                        d.getAmountMinor(),
                        d.getUnallocatedAmountMinor(),
                        d.getCurrencyCode(),
                        d.getStatus().name(),
                        d.getReceivedAt()))
                .toList();

        List<AdminUserExecutionDto> executionDtos = splitExecutionRepository
                .findAllByUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 10))
                .getContent()
                .stream()
                .map(e -> new AdminUserExecutionDto(
                        e.getId(),
                        e.getTriggerType().name(),
                        e.getBaseSalaryMinor(),
                        e.getTotalAllocatedMinor(),
                        e.getRemainderMinor(),
                        e.getCurrencyCode(),
                        e.getStatus().name(),
                        e.getStartedAt(),
                        e.getCompletedAt()))
                .toList();

        return new AdminUserDetailResponse(
                user.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                user.getPhoneNumber(),
                user.getCountryCode(),
                user.getCurrencyCode(),
                user.getTimezone(),
                user.getKycStatus().name(),
                user.isEmailVerified(),
                user.isActive(),
                user.getCreatedAt(),
                latestKyc,
                salaryDetail,
                walletDtos,
                beneficiaryDtos,
                ruleDtos,
                depositDtos,
                executionDtos);
    }

    @Transactional
    public AdminUserDetailResponse updateUserStatus(
            UUID adminId,
            UUID targetUserId,
            UpdateUserStatusRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = findCustomerOrThrow(targetUserId);
        user.setActive(request.active());
        userRepository.save(user);

        if (!request.active()) {
            refreshTokenRepository.revokeAllForUser(targetUserId, Instant.now());
        }

        String reason = request.reason() != null && !request.reason().isBlank()
                ? request.reason().trim()
                : (request.active() ? "Reactivated by administrator" : "Suspended by administrator");

        auditLogService.record(
                adminId,
                UserRole.ADMIN.name(),
                request.active() ? "ADMIN_USER_ACTIVATED" : "ADMIN_USER_SUSPENDED",
                "USER",
                targetUserId.toString(),
                Map.of("active", request.active(), "reason", reason),
                ipAddress,
                userAgent);

        return getUserDetail(targetUserId);
    }

    @Transactional
    public AdminUserDetailResponse reviewUserKyc(
            UUID adminId,
            UUID targetUserId,
            AdminKycReviewRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = findCustomerOrThrow(targetUserId);
        String decision = request.decision().trim().toUpperCase(Locale.ROOT);
        if (!"APPROVE".equals(decision) && !"REJECT".equals(decision)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_KYC_DECISION",
                    "Decision must be APPROVE or REJECT");
        }

        boolean approve = "APPROVE".equals(decision);
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (!approve && reason.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "KYC_REJECTION_REASON_REQUIRED",
                    "Please provide a clear rejection reason for the customer");
        }

        VerificationStatus nextStatus = approve
                ? VerificationStatus.APPROVED
                : VerificationStatus.REJECTED;

        KycVerificationEntity kyc = kycRepository.findTopByUserIdOrderByCreatedAtDesc(targetUserId)
                .orElseGet(() -> new KycVerificationEntity(
                        targetUserId,
                        user.getCountryCode() != null ? user.getCountryCode() : "NG",
                        "ADMIN_REVIEW",
                        "MANUAL",
                        "ADMIN_MANUAL",
                        "ADMIN_MANUAL",
                        "ADMIN-" + UUID.randomUUID().toString().substring(0, 8),
                        nextStatus,
                        approve ? null : reason));

        kyc.applyWebhookStatus(nextStatus, approve ? null : reason);
        kycRepository.save(kyc);

        user.updateKycStatus(nextStatus);
        userRepository.save(user);

        if (approve) {
            salaryAccountService.provisionForVerifiedUser(targetUserId, ipAddress, userAgent);
            if (notificationService != null) {
                notificationService.createInAppNotification(
                        targetUserId,
                        "KYC_APPROVED",
                        "Identity verification approved",
                        "Your identity was approved and your PaySplit Salary Account is active.",
                        "/dashboard",
                        Map.of("reviewedBy", adminId.toString()));
            }
        } else if (notificationService != null) {
            notificationService.createInAppNotification(
                    targetUserId,
                    "KYC_REJECTED",
                    "Identity verification needs attention",
                    "Verification was rejected: " + reason,
                    "/onboarding/kyc",
                    Map.of("reviewedBy", adminId.toString()));
        }

        auditLogService.record(
                adminId,
                UserRole.ADMIN.name(),
                approve ? "ADMIN_KYC_APPROVED" : "ADMIN_KYC_REJECTED",
                "KYC_VERIFICATION",
                kyc.getId().toString(),
                Map.of("targetUserId", targetUserId.toString(), "reason", reason),
                ipAddress,
                userAgent);

        return getUserDetail(targetUserId);
    }

    @Transactional(readOnly = true)
    public AdminTestPayInPageResponse listTestPayIns(int page, int size) {
        int boundedPage = Math.max(page, 0);
        int boundedSize = Math.min(Math.max(size, 1), 50);

        Page<AdminTestPayInEntity> pageResult = adminTestPayInRepository
                .findAllByOrderByCreatedAtDesc(PageRequest.of(boundedPage, boundedSize));

        Map<UUID, UserEntity> usersById = userRepository.findAll().stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));

        List<AdminTestPayInDto> items = pageResult.getContent().stream()
                .map(entity -> toPayInDto(entity, usersById))
                .toList();

        return new AdminTestPayInPageResponse(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages());
    }

    @Transactional
    public AdminTestPayInDto simulateSalaryPayIn(
            UUID adminId,
            String idempotencyKey,
            SimulateSalaryPayInRequest request,
            String ipAddress,
            String userAgent) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "IDEMPOTENCY_KEY_REQUIRED",
                    "Idempotency-Key header is required when triggering a test salary pay-in");
        }
        String scopedKey = "admin-payin:" + idempotencyKey.trim();
        Optional<AdminTestPayInEntity> existing = adminTestPayInRepository.findByIdempotencyKey(scopedKey);
        if (existing.isPresent()) {
            Map<UUID, UserEntity> usersById = userRepository.findAll().stream()
                    .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
            return toPayInDto(existing.get(), usersById);
        }

        UserEntity targetUser = findCustomerOrThrow(request.userId());
        if (!targetUser.isActive()) {
            throw new ApiException(
                    HttpStatus.UNPROCESSABLE_CONTENT,
                    "USER_SUSPENDED",
                    "Cannot credit a suspended customer account");
        }

        SalaryAccountEntity salaryAccount = salaryAccountRepository.findByUserId(targetUser.getId())
                .filter(acc -> acc.getStatus() == SalaryAccountStatus.ACTIVE)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "SALARY_ACCOUNT_NOT_ACTIVE",
                        "Customer must have an active KYC-verified salary account before receiving pay-in"));

        String senderName = request.senderName() != null && !request.senderName().isBlank()
                ? request.senderName().trim()
                : (salaryAccount.getEmployerName() != null && !salaryAccount.getEmployerName().isBlank()
                        ? salaryAccount.getEmployerName()
                        : "Admin Sandbox Payroll");

        boolean autoSplit = request.triggerAutoSplit() == null || request.triggerAutoSplit();
        String providerRef = "ADM-SIM-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12)
                .toUpperCase(Locale.ROOT);

        SalaryDepositEntity deposit = salaryDepositService.recordConfirmedDeposit(
                targetUser.getId(),
                salaryAccount.getId(),
                "ADMIN_SIMULATION",
                providerRef,
                senderName,
                request.amountMinor(),
                salaryAccount.getCurrencyCode(),
                Instant.now());

        UUID executionId = null;
        String status = "DEPOSIT_ONLY";
        if (autoSplit) {
            Optional<UUID> execOpt = splitExecutionService.executeAutomaticSplitForDeposit(deposit.getId());
            if (execOpt.isPresent()) {
                executionId = execOpt.get();
                status = splitExecutionRepository.findById(executionId)
                        .map(exec -> exec.getStatus().name())
                        .orElse("COMPLETED");
            } else {
                status = "NO_ACTIVE_RULES";
            }
        }

        String notes = request.notes() != null && !request.notes().isBlank()
                ? request.notes().trim()
                : null;

        AdminTestPayInEntity record = adminTestPayInRepository.save(new AdminTestPayInEntity(
                adminId,
                targetUser.getId(),
                salaryAccount.getId(),
                deposit.getId(),
                executionId,
                scopedKey,
                providerRef,
                senderName,
                request.amountMinor(),
                salaryAccount.getCurrencyCode(),
                autoSplit,
                status,
                notes));

        auditLogService.record(
                adminId,
                UserRole.ADMIN.name(),
                "ADMIN_TEST_PAYIN_TRIGGERED",
                "ADMIN_TEST_PAYIN",
                record.getId().toString(),
                Map.of(
                        "targetUserId", targetUser.getId().toString(),
                        "amountMinor", request.amountMinor(),
                        "triggerAutoSplit", autoSplit,
                        "status", status),
                ipAddress,
                userAgent);

        Map<UUID, UserEntity> usersById = new HashMap<>();
        userRepository.findById(adminId).ifPresent(a -> usersById.put(a.getId(), a));
        usersById.put(targetUser.getId(), targetUser);
        return toPayInDto(record, usersById);
    }

    @Transactional(readOnly = true)
    public AdminTransactionsPageResponse listGlobalTransactions(
            String type, String status, String search, int page, int size) {
        int boundedPage = Math.max(page, 0);
        int boundedSize = Math.min(Math.max(size, 1), 50);

        List<LedgerTransactionEntity> txs = ledgerTransactionRepository.findAllVisibleTransactions();
        if (txs.isEmpty()) {
            return new AdminTransactionsPageResponse(List.of(), boundedPage, boundedSize, 0L, 0);
        }

        List<UUID> txIds = txs.stream().map(LedgerTransactionEntity::getId).toList();
        Map<UUID, List<LedgerEntryEntity>> entriesByTxId = new HashMap<>();
        for (LedgerEntryEntity entry : ledgerEntryRepository.findAllByTransactionIdIn(txIds)) {
            entriesByTxId.computeIfAbsent(entry.getTransactionId(), ignored -> new ArrayList<>())
                    .add(entry);
        }

        Map<UUID, LedgerAccountEntity> accountsById = ledgerAccountRepository.findAll().stream()
                .collect(Collectors.toMap(LedgerAccountEntity::getId, Function.identity()));
        Map<UUID, UserEntity> usersById = userRepository.findAll().stream()
                .collect(Collectors.toMap(UserEntity::getId, Function.identity()));
        Map<UUID, ExternalTransferEntity> transferByHoldTxId = externalTransferRepository
                .findAllByOrderByCreatedAtDesc()
                .stream()
                .collect(Collectors.toMap(
                        ExternalTransferEntity::getHoldLedgerTransactionId,
                        Function.identity(),
                        (a, b) -> a));

        String cleanType = type == null ? "ALL" : type.trim().toUpperCase(Locale.ROOT);
        String cleanStatus = status == null ? "ALL" : status.trim().toUpperCase(Locale.ROOT);
        String cleanSearch = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);

        List<AdminTransactionItemDto> filtered = new ArrayList<>();
        for (LedgerTransactionEntity tx : txs) {
            List<LedgerEntryEntity> entries = entriesByTxId.getOrDefault(tx.getId(), List.of());
            UserEntity owner = resolveOwner(tx, entries, accountsById, usersById);
            ExternalTransferEntity transfer = transferByHoldTxId.get(tx.getId());

            long amountMinor = entries.stream()
                    .filter(e -> e.getDirection() == LedgerDirection.CREDIT)
                    .mapToLong(LedgerEntryEntity::getAmountMinor)
                    .sum();
            String currency = entries.isEmpty() ? "NGN" : entries.getFirst().getCurrencyCode();
            String direction = resolveDirection(tx.getTransactionType());
            String txStatus = resolveStatus(tx.getTransactionType(), transfer);
            String providerRef = transfer != null
                    ? transfer.getProviderReference()
                    : (tx.getMetadata() != null && tx.getMetadata().get("providerReference") != null
                            ? String.valueOf(tx.getMetadata().get("providerReference"))
                            : null);

            AdminTransactionItemDto item = new AdminTransactionItemDto(
                    tx.getId(),
                    tx.getReferenceCode(),
                    owner != null ? owner.getId() : null,
                    owner != null ? owner.getFirstName() + " " + owner.getLastName() : "System",
                    owner != null ? owner.getEmail() : "",
                    tx.getTransactionType().name(),
                    direction,
                    tx.getDescription(),
                    txStatus,
                    amountMinor,
                    currency,
                    providerRef,
                    tx.getCreatedAt());

            if (!"ALL".equals(cleanType) && !cleanType.equals(item.transactionType())) {
                continue;
            }
            if (!"ALL".equals(cleanStatus) && !cleanStatus.equals(item.status())) {
                continue;
            }
            if (!cleanSearch.isEmpty()) {
                String haystack = (item.referenceCode()
                        + " "
                        + item.userName()
                        + " "
                        + item.userEmail()
                        + " "
                        + item.title()).toLowerCase(Locale.ROOT);
                if (!haystack.contains(cleanSearch)) {
                    continue;
                }
            }
            filtered.add(item);
        }

        int totalElements = filtered.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / boundedSize);
        int fromIdx = Math.min(boundedPage * boundedSize, totalElements);
        int toIdx = Math.min(fromIdx + boundedSize, totalElements);

        return new AdminTransactionsPageResponse(
                filtered.subList(fromIdx, toIdx),
                boundedPage,
                boundedSize,
                totalElements,
                totalPages);
    }

    @Transactional(readOnly = true)
    public AdminAuditLogPageResponse listAuditLogs(String search, int page, int size) {
        int boundedPage = Math.max(page, 0);
        int boundedSize = Math.min(Math.max(size, 1), 50);
        PageRequest pageable = PageRequest.of(boundedPage, boundedSize);
        String cleanSearch = search == null ? "" : search.trim();

        Page<AuditLogEntity> pageResult = cleanSearch.isEmpty()
                ? auditLogRepository.findAllByOrderByCreatedAtDesc(pageable)
                : auditLogRepository
                        .findAllByActionContainingIgnoreCaseOrEntityTypeContainingIgnoreCaseOrderByCreatedAtDesc(
                                cleanSearch, cleanSearch, pageable);

        Map<UUID, String> emailByUserId = userRepository.findAll().stream()
                .collect(Collectors.toMap(UserEntity::getId, UserEntity::getEmail));

        List<AdminAuditLogItemDto> items = pageResult.getContent().stream()
                .map(entry -> new AdminAuditLogItemDto(
                        entry.getId(),
                        entry.getActorId(),
                        entry.getActorId() != null ? emailByUserId.get(entry.getActorId()) : null,
                        entry.getActorRole(),
                        entry.getAction(),
                        entry.getEntityType(),
                        entry.getEntityId(),
                        entry.getIpAddress(),
                        entry.getCreatedAt()))
                .toList();

        return new AdminAuditLogPageResponse(
                items,
                pageResult.getNumber(),
                pageResult.getSize(),
                pageResult.getTotalElements(),
                pageResult.getTotalPages());
    }

    @Transactional(readOnly = true)
    public AdminSystemStatusResponse getSystemStatus() {
        boolean paystackReady = paystackProperties.secretKey() != null
                && !paystackProperties.secretKey().isBlank();
        boolean dojahReady = dojahProperties.appId() != null
                && !dojahProperties.appId().isBlank()
                && dojahProperties.secretKey() != null
                && !dojahProperties.secretKey().isBlank();
        boolean resendReady = resendProperties.apiKey() != null
                && !resendProperties.apiKey().isBlank()
                && !resendProperties.apiKey().startsWith("re_placeholder");
        boolean emailReady = (brevoEmailAdapter != null && brevoEmailAdapter.isConfigured())
                || resendReady;

        long totalWebhooks = webhookEventRepository.count();
        long failedWebhooks = webhookEventRepository.countByStatus("FAILED");
        long pendingTransfers = externalTransferRepository.countByStatusIn(
                EnumSet.of(TransferStatus.PENDING, TransferStatus.RETRYING));
        long failedTransfers = externalTransferRepository.countByStatusIn(
                EnumSet.of(TransferStatus.FAILED, TransferStatus.REVERSED));

        List<AdminWebhookSummaryDto> recentWebhooks = webhookEventRepository
                .findAllByOrderByReceivedAtDesc(PageRequest.of(0, 10))
                .getContent()
                .stream()
                .map(AdminOperationsService::toWebhookDto)
                .toList();

        return new AdminSystemStatusResponse(
                paystackReady,
                dojahReady,
                emailReady,
                appProperties.defaultCurrency(),
                appProperties.defaultTimezone(),
                totalWebhooks,
                failedWebhooks,
                pendingTransfers,
                failedTransfers,
                recentWebhooks);
    }

    private UserEntity findCustomerOrThrow(UUID userId) {
        return userRepository.findById(userId)
                .filter(user -> user.getRole() == UserRole.CUSTOMER)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Customer account not found"));
    }

    private AdminUserRowDto toUserRow(UserEntity user, SalaryAccountEntity salaryAccount) {
        int walletCount = walletRepository.findAllByUserIdAndArchivedFalseOrderByCreatedAtDesc(user.getId())
                .size();
        int beneficiaryCount = beneficiaryRepository
                .findAllByUserIdAndStatusNotOrderByCreatedAtDesc(user.getId(), BeneficiaryStatus.DELETED)
                .size();
        int activeRuleCount = splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        user.getId(), SplitRuleStatus.ACTIVE)
                .size();
        long totalReceived = salaryDepositRepository.findAllByUserIdOrderByReceivedAtDesc(user.getId())
                .stream()
                .mapToLong(SalaryDepositEntity::getAmountMinor)
                .sum();

        return new AdminUserRowDto(
                user.getId(),
                user.getFirstName(),
                user.getLastName(),
                user.getEmail(),
                user.getPhoneNumber(),
                user.getCountryCode(),
                user.getKycStatus().name(),
                user.isActive(),
                user.isEmailVerified(),
                salaryAccount != null,
                salaryAccount != null ? salaryAccount.getBankName() : null,
                salaryAccount != null
                        ? MaskingUtils.maskIdentifier(salaryAccount.getAccountNumber())
                        : null,
                walletCount,
                beneficiaryCount,
                activeRuleCount,
                totalReceived,
                user.getCreatedAt());
    }

    private static AdminTestPayInDto toPayInDto(
            AdminTestPayInEntity entity, Map<UUID, UserEntity> usersById) {
        UserEntity admin = usersById.get(entity.getAdminUserId());
        UserEntity target = usersById.get(entity.getTargetUserId());
        String targetName = target != null
                ? target.getFirstName() + " " + target.getLastName()
                : "Customer";
        return new AdminTestPayInDto(
                entity.getId(),
                entity.getAdminUserId(),
                admin != null ? admin.getEmail() : "",
                entity.getTargetUserId(),
                targetName,
                target != null ? target.getEmail() : "",
                entity.getSalaryAccountId(),
                entity.getSalaryDepositId(),
                entity.getSplitExecutionId(),
                entity.getIdempotencyKey(),
                entity.getProviderReference(),
                entity.getSenderName(),
                entity.getAmountMinor(),
                entity.getCurrencyCode(),
                entity.isTriggerAutoSplit(),
                entity.getStatus(),
                entity.getNotes(),
                entity.getCreatedAt());
    }

    private static UserEntity resolveOwner(
            LedgerTransactionEntity tx,
            List<LedgerEntryEntity> entries,
            Map<UUID, LedgerAccountEntity> accountsById,
            Map<UUID, UserEntity> usersById) {
        for (LedgerEntryEntity entry : entries) {
            LedgerAccountEntity account = accountsById.get(entry.getAccountId());
            if (account != null && account.getUserId() != null) {
                UserEntity user = usersById.get(account.getUserId());
                if (user != null) {
                    return user;
                }
            }
        }
        if (tx.getMetadata() != null && tx.getMetadata().get("userId") != null) {
            try {
                return usersById.get(UUID.fromString(String.valueOf(tx.getMetadata().get("userId"))));
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }
        return null;
    }

    private static String resolveDirection(LedgerTransactionType type) {
        return switch (type) {
            case SALARY_DEPOSIT, SPLIT_PAYOUT_REVERSED -> "IN";
            case SPLIT_ALLOCATION, WALLET_MOVE_TO_SALARY -> "INTERNAL";
            case SPLIT_PAYOUT_HOLD, SPLIT_PAYOUT_SETTLED -> "OUT";
            case MANUAL_ADJUSTMENT -> "INTERNAL";
        };
    }

    private static String resolveStatus(
            LedgerTransactionType type, ExternalTransferEntity transfer) {
        if (type == LedgerTransactionType.SPLIT_PAYOUT_HOLD && transfer != null) {
            return switch (transfer.getStatus()) {
                case SUCCESS -> "COMPLETED";
                case INITIATED -> "PENDING";
                case PENDING, RETRYING, FAILED, REVERSED -> transfer.getStatus().name();
            };
        }
        if (type == LedgerTransactionType.SPLIT_PAYOUT_REVERSED) {
            return "REVERSED";
        }
        return "COMPLETED";
    }

    private static AdminWebhookSummaryDto toWebhookDto(WebhookEventEntity event) {
        return new AdminWebhookSummaryDto(
                event.getId(),
                event.getProvider(),
                event.getProviderEventId(),
                event.getEventType(),
                event.getStatus(),
                event.getErrorMessage(),
                event.getReceivedAt(),
                event.getProcessedAt());
    }
}
