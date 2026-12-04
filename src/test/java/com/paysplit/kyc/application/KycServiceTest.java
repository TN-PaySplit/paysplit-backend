package com.paysplit.kyc.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.paysplit.account.application.SalaryAccountService;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.web.ApiException;
import com.paysplit.integration.dojah.DojahNigeriaVerificationAdapter;
import com.paysplit.integration.dojah.DojahProperties;
import com.paysplit.integration.international.InternationalVerificationAdapter;
import com.paysplit.kyc.api.OnboardingDtos.KycSummaryResponse;
import com.paysplit.kyc.api.OnboardingDtos.LivenessCompletionResponse;
import com.paysplit.kyc.api.OnboardingDtos.OnboardingStatusResponse;
import com.paysplit.kyc.api.OnboardingDtos.SalaryAccountSummary;
import com.paysplit.kyc.api.OnboardingDtos.SubmitLivenessRequest;
import com.paysplit.kyc.api.OnboardingDtos.UpdateProfileRequest;
import com.paysplit.kyc.api.OnboardingDtos.VerifyIdentityRequest;
import com.paysplit.kyc.domain.KycVerificationEntity;
import com.paysplit.kyc.domain.KycVerificationRepository;
import com.paysplit.kyc.domain.VerificationStatus;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class KycServiceTest {

    private UserRepository userRepository;
    private KycVerificationRepository kycRepository;
    private SalaryAccountService salaryAccountService;
    private AuditLogService auditLogService;
    private KycService kycService;
    private UUID userId;
    private UserEntity user;

    @BeforeEach
    void setUp() throws Exception {
        userRepository = mock(UserRepository.class);
        kycRepository = mock(KycVerificationRepository.class);
        salaryAccountService = mock(SalaryAccountService.class);
        auditLogService = mock(AuditLogService.class);

        DojahNigeriaVerificationAdapter dojahAdapter = new DojahNigeriaVerificationAdapter(
                new DojahProperties("https://sandbox.dojah.io", "", "", "secret"));
        InternationalVerificationAdapter intlAdapter = new InternationalVerificationAdapter();
        RegionRouter router = new RegionRouter(List.of(dojahAdapter, intlAdapter));

        kycService = new KycService(
                userRepository,
                kycRepository,
                router,
                salaryAccountService,
                auditLogService,
                JsonMapper.builder().build());

        userId = UUID.randomUUID();
        user = new UserEntity("ada@paysplit.ng", "hash", "Ada", "Okafor", UserRole.CUSTOMER, true);
        Field idField = UserEntity.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(user, userId);

        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.save(any(UserEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(kycRepository.save(any(KycVerificationEntity.class))).thenAnswer(inv -> {
            KycVerificationEntity entity = inv.getArgument(0);
            if (entity.getId() == null) {
                Field kycIdField = KycVerificationEntity.class.getDeclaredField("id");
                kycIdField.setAccessible(true);
                kycIdField.set(entity, UUID.randomUUID());
            }
            return entity;
        });
    }

    @Test
    void updateProfileNormalizesNigeriaPhoneAndCurrency() {
        when(kycRepository.findTopByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());
        OnboardingStatusResponse status = kycService.updateProfile(
                userId,
                new UpdateProfileRequest("ng", "234 803 456 7890", null, null),
                "127.0.0.1",
                "JUnit");

        assertThat(status.profileCompleted()).isTrue();
        assertThat(status.countryCode()).isEqualTo("NG");
        assertThat(status.currencyCode()).isEqualTo("NGN");
        assertThat(status.phoneNumber()).isEqualTo("+2348034567890");
        assertThat(status.nextStep()).isEqualTo("KYC");
    }

    @Test
    void verifyIdentityMasksIdentifierAndApprovesAfterLiveness() {
        user.updateProfile("NG", "+2348034567890", "NGN", "Africa/Lagos");

        KycSummaryResponse identityRes = kycService.verifyIdentity(
                userId,
                new VerifyIdentityRequest("NG", "BVN", "22234918239"),
                "127.0.0.1",
                "JUnit");

        assertThat(identityRes.kycStatus()).isEqualTo("IN_PROGRESS");
        assertThat(identityRes.idMasked()).isEqualTo("*******8239");
        assertThat(identityRes.providerName()).isEqualTo("DOJAH");

        ArgumentCaptor<KycVerificationEntity> captor =
                ArgumentCaptor.forClass(KycVerificationEntity.class);
        verify(kycRepository).save(captor.capture());
        KycVerificationEntity persisted = captor.getValue();
        assertThat(persisted.getIdMasked()).isEqualTo("*******8239");
        assertThat(persisted.getIdHash()).hasSize(64);

        when(kycRepository.findTopByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(Optional.of(persisted));
        SalaryAccountSummary summary = new SalaryAccountSummary(
                UUID.randomUUID(),
                "Wema Bank",
                "9012345678",
                "PaySplit / Ada Okafor",
                "NGN",
                "ACTIVE",
                null,
                null,
                null,
                null,
                SalaryAccountService.EXPECTED_PAYDAY_DISCLAIMER,
                Instant.now());
        when(salaryAccountService.provisionForVerifiedUser(eq(userId), any(), any()))
                .thenReturn(summary);

        LivenessCompletionResponse completion = kycService.submitLiveness(
                userId,
                new SubmitLivenessRequest("data:image/png;base64,iVBORw0KGgo="),
                "127.0.0.1",
                "JUnit");

        assertThat(completion.kyc().kycStatus()).isEqualTo("APPROVED");
        assertThat(completion.kyc().livenessPassed()).isTrue();
        assertThat(completion.salaryAccount().accountNumber()).isEqualTo("9012345678");
        assertThat(user.getKycStatus()).isEqualTo(VerificationStatus.APPROVED);
    }

    @Test
    void verifyIdentityRejectsInvalidSandboxBvnWith422() {
        assertThatThrownBy(() -> kycService.verifyIdentity(
                userId,
                new VerifyIdentityRequest("NG", "BVN", "00000000000"),
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("did not match a valid record");

        assertThat(user.getKycStatus()).isEqualTo(VerificationStatus.REJECTED);
    }
}
