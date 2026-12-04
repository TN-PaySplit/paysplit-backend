package com.paysplit.account.application;

import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.account.api.SalaryAccountDtos.SalaryAccountViewResponse;
import com.paysplit.account.api.SalaryAccountDtos.UpdateSalaryScheduleRequest;
import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.PaymentProvider.VirtualAccountDetails;
import com.paysplit.account.domain.PaymentProvider.VirtualAccountProvisionRequest;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.common.security.MaskingUtils;
import com.paysplit.common.web.ApiException;
import com.paysplit.kyc.domain.VerificationStatus;
import com.paysplit.ledger.application.LedgerService;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SalaryAccountService {

    public static final String EXPECTED_PAYDAY_DISCLAIMER =
            "Expected date only — splits execute only when a salary deposit is confirmed.";

    private final SalaryAccountRepository salaryAccountRepository;
    private final UserRepository userRepository;
    private final PaymentProvider paymentProvider;
    private final AuditLogService auditLogService;
    private final LedgerService ledgerService;

    public SalaryAccountService(
            SalaryAccountRepository salaryAccountRepository,
            UserRepository userRepository,
            PaymentProvider paymentProvider,
            AuditLogService auditLogService,
            LedgerService ledgerService) {
        this.salaryAccountRepository = salaryAccountRepository;
        this.userRepository = userRepository;
        this.paymentProvider = paymentProvider;
        this.auditLogService = auditLogService;
        this.ledgerService = ledgerService;
    }

    @Transactional
    public SalaryAccountSummary provisionForVerifiedUser(
            UUID userId, String ipAddress, String userAgent) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User account not found"));

        if (user.getKycStatus() != VerificationStatus.APPROVED) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "KYC_NOT_APPROVED",
                    "Complete identity verification before provisioning a salary account");
        }

        Optional<SalaryAccountEntity> existing = salaryAccountRepository.findByUserId(userId);
        if (existing.isPresent()) {
            SalaryAccountEntity entity = existing.get();
            ledgerService.getOrCreateUserSalaryAccount(
                    user.getId(), entity.getId(), entity.getCurrencyCode());
            return toSummary(entity, user.getTimezone());
        }

        VirtualAccountDetails details = paymentProvider.provisionVirtualAccount(
                new VirtualAccountProvisionRequest(
                        user.getId().toString(),
                        user.getEmail(),
                        user.getFirstName(),
                        user.getLastName(),
                        user.getPhoneNumber()));

        SalaryAccountEntity entity = new SalaryAccountEntity(
                user.getId(),
                "PAYSTACK",
                details.providerCustomerCode(),
                details.providerAccountId(),
                details.bankName(),
                details.accountNumber(),
                details.accountName(),
                user.getCurrencyCode(),
                details.active() ? SalaryAccountStatus.ACTIVE : SalaryAccountStatus.PENDING);
        entity = salaryAccountRepository.save(entity);
        ledgerService.getOrCreateUserSalaryAccount(
                user.getId(), entity.getId(), entity.getCurrencyCode());

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                "SALARY_ACCOUNT_PROVISIONED",
                "SALARY_ACCOUNT",
                entity.getId().toString(),
                Map.of(
                        "bankName", entity.getBankName(),
                        "maskedAccountNumber", MaskingUtils.maskIdentifier(entity.getAccountNumber())),
                ipAddress,
                userAgent);

        return toSummary(entity, user.getTimezone());
    }

    @Transactional(readOnly = true)
    public SalaryAccountViewResponse getSalaryAccount(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User account not found"));

        Optional<SalaryAccountEntity> accountOpt = salaryAccountRepository.findByUserId(userId);
        SalaryAccountSummary summary = accountOpt
                .map(entity -> toSummary(entity, user.getTimezone()))
                .orElse(null);

        return new SalaryAccountViewResponse(
                summary != null, user.getKycStatus().name(), summary);
    }

    @Transactional
    public SalaryAccountViewResponse updateSchedule(
            UUID userId,
            UpdateSalaryScheduleRequest request,
            String ipAddress,
            String userAgent) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User account not found"));

        SalaryAccountEntity account = salaryAccountRepository.findByUserId(userId)
                .orElseThrow(() -> new ApiException(
                        HttpStatus.FORBIDDEN,
                        "SALARY_ACCOUNT_NOT_ACTIVE",
                        "Provision an active salary collection account first"));

        account.updateSchedule(
                request.employerName().trim(),
                request.expectedSalaryMinor(),
                request.expectedSalaryDay().shortValue());
        account = salaryAccountRepository.save(account);

        auditLogService.record(
                user.getId(),
                user.getRole().name(),
                "SALARY_SCHEDULE_UPDATED",
                "SALARY_ACCOUNT",
                account.getId().toString(),
                Map.of(
                        "employerName", account.getEmployerName(),
                        "expectedSalaryDay", account.getExpectedSalaryDay()),
                ipAddress,
                userAgent);

        return new SalaryAccountViewResponse(
                true,
                user.getKycStatus().name(),
                toSummary(account, user.getTimezone()));
    }

    @Transactional(readOnly = true)
    public SalaryAccountSummary findSummary(UUID userId, String timezone) {
        return salaryAccountRepository.findByUserId(userId)
                .map(entity -> toSummary(entity, timezone))
                .orElse(null);
    }

    public static LocalDate computeNextExpectedPayday(
            int dayOfMonth, ZoneId zone, LocalDate referenceDate) {
        LocalDate base = referenceDate != null ? referenceDate : LocalDate.now(zone);
        YearMonth currentMonth = YearMonth.from(base);
        int clampedDay = Math.min(Math.max(dayOfMonth, 1), currentMonth.lengthOfMonth());
        LocalDate candidate = currentMonth.atDay(clampedDay);
        if (candidate.isBefore(base)) {
            YearMonth nextMonth = currentMonth.plusMonths(1L);
            int nextClampedDay = Math.min(Math.max(dayOfMonth, 1), nextMonth.lengthOfMonth());
            return nextMonth.atDay(nextClampedDay);
        }
        return candidate;
    }

    public static SalaryAccountSummary toSummary(SalaryAccountEntity entity, String timezone) {
        ZoneId zone;
        try {
            zone = ZoneId.of(timezone != null && !timezone.isBlank() ? timezone : "Africa/Lagos");
        } catch (RuntimeException ex) {
            zone = ZoneId.of("Africa/Lagos");
        }
        LocalDate nextExpectedPayday = entity.getExpectedSalaryDay() != null
                ? computeNextExpectedPayday(entity.getExpectedSalaryDay().intValue(), zone, null)
                : null;
        return new SalaryAccountSummary(
                entity.getId(),
                entity.getBankName(),
                entity.getAccountNumber(),
                entity.getAccountName(),
                entity.getCurrencyCode(),
                entity.getStatus().name(),
                entity.getEmployerName(),
                entity.getExpectedSalaryMinor(),
                entity.getExpectedSalaryDay() != null
                        ? entity.getExpectedSalaryDay().intValue()
                        : null,
                nextExpectedPayday,
                EXPECTED_PAYDAY_DISCLAIMER,
                entity.getProvisionedAt());
    }
}
