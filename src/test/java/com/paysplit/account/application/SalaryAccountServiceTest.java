package com.paysplit.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.account.api.SalaryAccountDtos.SalaryAccountViewResponse;
import com.paysplit.account.api.SalaryAccountDtos.UpdateSalaryScheduleRequest;
import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.SalaryAccountEntity;
import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.account.domain.SalaryAccountStatus;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.web.ApiException;
import com.paysplit.integration.paystack.PaystackPaymentAdapter;
import com.paysplit.integration.paystack.PaystackProperties;
import com.paysplit.kyc.domain.VerificationStatus;
import com.paysplit.ledger.application.LedgerService;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SalaryAccountServiceTest {

    private SalaryAccountRepository salaryAccountRepository;
    private UserRepository userRepository;
    private PaymentProvider paymentProvider;
    private SalaryAccountService service;
    private UUID userId;
    private UserEntity user;

    @BeforeEach
    void setUp() throws Exception {
        salaryAccountRepository = mock(SalaryAccountRepository.class);
        userRepository = mock(UserRepository.class);
        paymentProvider = new PaystackPaymentAdapter(
                new PaystackProperties("https://api.paystack.co", "", "wema-bank"));
        AuditLogService auditLogService = mock(AuditLogService.class);
        LedgerService ledgerService = mock(LedgerService.class);

        service = new SalaryAccountService(
                salaryAccountRepository,
                userRepository,
                paymentProvider,
                auditLogService,
                ledgerService);

        userId = UUID.randomUUID();
        user = new UserEntity("ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        Field idField = UserEntity.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(user, userId);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(salaryAccountRepository.save(any(SalaryAccountEntity.class))).thenAnswer(inv -> {
            SalaryAccountEntity entity = inv.getArgument(0);
            if (entity.getId() == null) {
                Field entityIdField = SalaryAccountEntity.class.getDeclaredField("id");
                entityIdField.setAccessible(true);
                entityIdField.set(entity, UUID.randomUUID());
            }
            return entity;
        });
    }

    @Test
    void provisionRequiresKycApproved() {
        assertThatThrownBy(() -> service.provisionForVerifiedUser(userId, "127.0.0.1", "JUnit"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("identity verification");
    }

    @Test
    void provisionIsIdempotentForVerifiedUsers() {
        user.updateKycStatus(VerificationStatus.APPROVED);
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.empty());

        SalaryAccountSummary created =
                service.provisionForVerifiedUser(userId, "127.0.0.1", "JUnit");
        assertThat(created.bankName()).isEqualTo("Wema Bank");
        assertThat(created.accountNumber()).matches("^90\\d{8}$");
        assertThat(created.status()).isEqualTo("ACTIVE");

        SalaryAccountEntity existingEntity = new SalaryAccountEntity(
                userId,
                "PAYSTACK",
                "CUS_1",
                "DVA_1",
                "Wema Bank",
                created.accountNumber(),
                "PaySplit / Ada Okafor",
                "NGN",
                SalaryAccountStatus.ACTIVE);
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.of(existingEntity));

        SalaryAccountSummary second =
                service.provisionForVerifiedUser(userId, "127.0.0.1", "JUnit");
        assertThat(second.accountNumber()).isEqualTo(created.accountNumber());
        verify(salaryAccountRepository, never()).delete(any());
    }

    @Test
    void updateScheduleAndShortMonthClampingWorkCorrectly() {
        user.updateKycStatus(VerificationStatus.APPROVED);
        SalaryAccountEntity entity = new SalaryAccountEntity(
                userId,
                "PAYSTACK",
                "CUS_1",
                "DVA_1",
                "Wema Bank",
                "9012345678",
                "PaySplit / Ada Okafor",
                "NGN",
                SalaryAccountStatus.ACTIVE);
        when(salaryAccountRepository.findByUserId(userId)).thenReturn(Optional.of(entity));

        SalaryAccountViewResponse updated = service.updateSchedule(
                userId,
                new UpdateSalaryScheduleRequest("Talent Nation", 85_000_000L, 28),
                "127.0.0.1",
                "JUnit");

        assertThat(updated.account().employerName()).isEqualTo("Talent Nation");
        assertThat(updated.account().expectedSalaryMinor()).isEqualTo(85_000_000L);
        assertThat(updated.account().expectedSalaryDay()).isEqualTo(28);
        assertThat(updated.account().expectedPaydayDisclaimer())
                .contains("splits execute only when a salary deposit is confirmed");

        ZoneId lagos = ZoneId.of("Africa/Lagos");
        assertThat(SalaryAccountService.computeNextExpectedPayday(
                31, lagos, LocalDate.of(2026, 2, 10)))
                .isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(SalaryAccountService.computeNextExpectedPayday(
                31, lagos, LocalDate.of(2028, 2, 10)))
                .isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(SalaryAccountService.computeNextExpectedPayday(
                28, lagos, LocalDate.of(2026, 1, 30)))
                .isEqualTo(LocalDate.of(2026, 2, 28));
    }
}
