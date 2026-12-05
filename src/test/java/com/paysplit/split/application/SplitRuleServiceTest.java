package com.paysplit.split.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paysplit.account.domain.SalaryAccountRepository;
import com.paysplit.audit.AuditLogService;
import com.paysplit.auth.domain.UserEntity;
import com.paysplit.auth.domain.UserRepository;
import com.paysplit.auth.domain.UserRole;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.WalletCategory;
import com.paysplit.destination.domain.WalletEntity;
import com.paysplit.destination.domain.WalletRepository;
import com.paysplit.ledger.application.LedgerService;
import com.paysplit.ledger.domain.LedgerAccountRepository;
import com.paysplit.split.api.SplitDtos.CreateSplitRuleRequest;
import com.paysplit.split.api.SplitDtos.SplitRuleResponse;
import com.paysplit.split.api.SplitDtos.UpdateSplitRuleStatusRequest;
import com.paysplit.split.domain.SalaryDepositRepository;
import com.paysplit.split.domain.SplitAllocationType;
import com.paysplit.split.domain.SplitDestinationType;
import com.paysplit.split.domain.SplitExecutionItemRepository;
import com.paysplit.split.domain.SplitRuleEntity;
import com.paysplit.split.domain.SplitRuleRepository;
import com.paysplit.split.domain.SplitRuleStatus;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class SplitRuleServiceTest {

    private SplitRuleRepository splitRuleRepository;
    private WalletRepository walletRepository;
    private BeneficiaryRepository beneficiaryRepository;
    private UserRepository userRepository;
    private SplitRuleService service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        splitRuleRepository = mock(SplitRuleRepository.class);
        walletRepository = mock(WalletRepository.class);
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        SalaryAccountRepository salaryAccountRepository = mock(SalaryAccountRepository.class);
        SalaryDepositRepository salaryDepositRepository = mock(SalaryDepositRepository.class);
        SplitExecutionItemRepository splitExecutionItemRepository =
                mock(SplitExecutionItemRepository.class);
        LedgerAccountRepository ledgerAccountRepository = mock(LedgerAccountRepository.class);
        LedgerService ledgerService = mock(LedgerService.class);
        userRepository = mock(UserRepository.class);
        AuditLogService auditLogService = mock(AuditLogService.class);

        service = new SplitRuleService(
                splitRuleRepository,
                walletRepository,
                beneficiaryRepository,
                salaryAccountRepository,
                salaryDepositRepository,
                splitExecutionItemRepository,
                ledgerAccountRepository,
                ledgerService,
                userRepository,
                auditLogService);
        userId = UUID.randomUUID();
    }

    @Test
    void createRuleRejectsDuplicateDestinationWithExistingRuleMetadata() throws Exception {
        UUID walletId = UUID.randomUUID();
        UUID existingRuleId = UUID.randomUUID();
        SplitRuleEntity existing = new SplitRuleEntity(
                userId,
                "Emergency Buffer",
                SplitDestinationType.WALLET,
                walletId,
                SplitAllocationType.PERCENTAGE,
                null,
                2000,
                (short) 1,
                SplitRuleStatus.ACTIVE,
                "NGN");
        setId(existing, existingRuleId);

        when(splitRuleRepository
                .findByUserIdAndDestinationTypeAndDestinationIdAndDeletedAtIsNull(
                        userId, SplitDestinationType.WALLET, walletId))
                .thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.createRule(
                userId,
                new CreateSplitRuleRequest(
                        "Second Rule",
                        SplitDestinationType.WALLET,
                        walletId,
                        SplitAllocationType.FIXED,
                        50_000_00L,
                        null,
                        2,
                        SplitRuleStatus.ACTIVE),
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(apiEx.getCode()).isEqualTo("RULE_ALREADY_EXISTS_FOR_DESTINATION");
                    assertThat(apiEx.getProperties())
                            .containsEntry("existingRuleId", existingRuleId.toString())
                            .containsEntry("existingRuleName", "Emergency Buffer");
                });
    }

    @Test
    void createRuleRejectsActivePercentageSumOver10000BpsAndAllowsPausedHeadroom() throws Exception {
        UUID w1 = UUID.randomUUID();
        UUID w2 = UUID.randomUUID();
        WalletEntity wallet2 = new WalletEntity(
                userId, "Rent Vault", WalletCategory.RENT, "#2689D4", null, UUID.randomUUID());
        setId(wallet2, w2);

        SplitRuleEntity active80 = new SplitRuleEntity(
                userId,
                "Primary Savings",
                SplitDestinationType.WALLET,
                w1,
                SplitAllocationType.PERCENTAGE,
                null,
                8000,
                (short) 1,
                SplitRuleStatus.ACTIVE,
                "NGN");
        setId(active80, UUID.randomUUID());

        when(splitRuleRepository
                .findByUserIdAndDestinationTypeAndDestinationIdAndDeletedAtIsNull(
                        userId, SplitDestinationType.WALLET, w2))
                .thenReturn(Optional.empty());
        when(walletRepository.findByIdAndUserIdAndArchivedFalse(w2, userId))
                .thenReturn(Optional.of(wallet2));
        when(splitRuleRepository
                .findAllByUserIdAndStatusAndDeletedAtIsNullOrderByPriorityAscCreatedAtAsc(
                        userId, SplitRuleStatus.ACTIVE))
                .thenReturn(List.of(active80));

        assertThatThrownBy(() -> service.createRule(
                userId,
                new CreateSplitRuleRequest(
                        "Rent Split",
                        SplitDestinationType.WALLET,
                        w2,
                        SplitAllocationType.PERCENTAGE,
                        null,
                        2500,
                        2,
                        SplitRuleStatus.ACTIVE),
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getCode()).isEqualTo("PERCENTAGE_TOTAL_EXCEEDED");
                });

        when(userRepository.findById(userId)).thenReturn(Optional.of(
                new UserEntity("ada@paysplit.ng", "h", "Ada", "O", UserRole.CUSTOMER, true)));
        when(splitRuleRepository.save(any(SplitRuleEntity.class))).thenAnswer(inv -> {
            SplitRuleEntity saved = inv.getArgument(0);
            setId(saved, UUID.randomUUID());
            return saved;
        });

        SplitRuleResponse pausedRes = service.createRule(
                userId,
                new CreateSplitRuleRequest(
                        "Rent Split",
                        SplitDestinationType.WALLET,
                        w2,
                        SplitAllocationType.PERCENTAGE,
                        null,
                        2500,
                        2,
                        SplitRuleStatus.PAUSED),
                "127.0.0.1",
                "JUnit");
        assertThat(pausedRes.status()).isEqualTo(SplitRuleStatus.PAUSED);

        SplitRuleEntity pausedRule = new SplitRuleEntity(
                userId,
                "Rent Split",
                SplitDestinationType.WALLET,
                w2,
                SplitAllocationType.PERCENTAGE,
                null,
                2500,
                (short) 2,
                SplitRuleStatus.PAUSED,
                "NGN");
        setId(pausedRule, pausedRes.id());
        when(splitRuleRepository.findByIdAndUserIdAndDeletedAtIsNull(pausedRes.id(), userId))
                .thenReturn(Optional.of(pausedRule));

        assertThatThrownBy(() -> service.updateRuleStatus(
                userId,
                pausedRes.id(),
                new UpdateSplitRuleStatusRequest(SplitRuleStatus.ACTIVE),
                "127.0.0.1",
                "JUnit"))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).getCode())
                        .isEqualTo("PERCENTAGE_TOTAL_EXCEEDED"));
    }

    @Test
    void softDeletedRuleCanBeRecreatedForSameDestination() throws Exception {
        UUID walletId = UUID.randomUUID();
        WalletEntity wallet = new WalletEntity(
                userId, "Savings", WalletCategory.SAVINGS, "#2689D4", null, UUID.randomUUID());
        setId(wallet, walletId);

        UUID oldRuleId = UUID.randomUUID();
        SplitRuleEntity oldRule = new SplitRuleEntity(
                userId,
                "Old Savings",
                SplitDestinationType.WALLET,
                walletId,
                SplitAllocationType.FIXED,
                10_000_00L,
                null,
                (short) 1,
                SplitRuleStatus.ACTIVE,
                "NGN");
        setId(oldRule, oldRuleId);

        when(splitRuleRepository.findByIdAndUserIdAndDeletedAtIsNull(oldRuleId, userId))
                .thenReturn(Optional.of(oldRule));
        service.deleteRule(userId, oldRuleId, "127.0.0.1", "JUnit");
        assertThat(oldRule.getDeletedAt()).isNotNull();

        when(splitRuleRepository
                .findByUserIdAndDestinationTypeAndDestinationIdAndDeletedAtIsNull(
                        userId, SplitDestinationType.WALLET, walletId))
                .thenReturn(Optional.empty());
        when(walletRepository.findByIdAndUserIdAndArchivedFalse(walletId, userId))
                .thenReturn(Optional.of(wallet));
        when(userRepository.findById(userId)).thenReturn(Optional.of(
                new UserEntity("ada@paysplit.ng", "h", "Ada", "O", UserRole.CUSTOMER, true)));
        when(splitRuleRepository.save(any(SplitRuleEntity.class))).thenAnswer(inv -> {
            SplitRuleEntity saved = inv.getArgument(0);
            setId(saved, UUID.randomUUID());
            return saved;
        });

        SplitRuleResponse recreated = service.createRule(
                userId,
                new CreateSplitRuleRequest(
                        "New Savings",
                        SplitDestinationType.WALLET,
                        walletId,
                        SplitAllocationType.FIXED,
                        20_000_00L,
                        null,
                        1,
                        SplitRuleStatus.ACTIVE),
                "127.0.0.1",
                "JUnit");
        assertThat(recreated.name()).isEqualTo("New Savings");
        assertThat(recreated.fixedAmountMinor()).isEqualTo(20_000_00L);
    }

    private static void setId(Object entity, UUID id) throws Exception {
        Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(entity, id);
    }
}
