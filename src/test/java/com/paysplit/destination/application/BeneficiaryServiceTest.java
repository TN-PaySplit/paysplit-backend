package com.paysplit.destination.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.paysplit.audit.AuditLogService;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.api.DestinationDtos.BeneficiaryResponse;
import com.paysplit.destination.api.DestinationDtos.CreateBeneficiaryRequest;
import com.paysplit.destination.api.DestinationDtos.ResolveBankAccountResponse;
import com.paysplit.destination.api.DestinationDtos.UpdateBeneficiaryRequest;
import com.paysplit.destination.domain.BeneficiaryEntity;
import com.paysplit.destination.domain.BeneficiaryRepository;
import com.paysplit.destination.domain.BeneficiaryStatus;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BeneficiaryServiceTest {

    private BeneficiaryRepository beneficiaryRepository;
    private BankDirectoryService bankDirectoryService;
    private BeneficiaryService service;
    private UUID userId;

    @BeforeEach
    void setUp() {
        beneficiaryRepository = mock(BeneficiaryRepository.class);
        bankDirectoryService = mock(BankDirectoryService.class);
        AuditLogService auditLogService = mock(AuditLogService.class);
        service = new BeneficiaryService(
                beneficiaryRepository, bankDirectoryService, auditLogService);
        userId = UUID.randomUUID();
    }

    @Test
    void createBeneficiaryUsesResolvedAccountNameAndMasksInList() throws Exception {
        when(beneficiaryRepository.existsByUserIdAndBankCodeAndAccountNumberAndStatusNot(
                        userId, "058", "0123456789", BeneficiaryStatus.DELETED))
                .thenReturn(false);
        when(bankDirectoryService.resolveBankAccount("058", "0123456789"))
                .thenReturn(new ResolveBankAccountResponse(
                        "058", "GTBank", "0123456789", "CHIDERA EZE"));

        UUID benId = UUID.randomUUID();
        when(beneficiaryRepository.save(any(BeneficiaryEntity.class))).thenAnswer(inv -> {
            BeneficiaryEntity entity = inv.getArgument(0);
            setId(entity, benId);
            return entity;
        });

        BeneficiaryResponse created = service.createBeneficiary(
                userId,
                new CreateBeneficiaryRequest("058", "0123456789", "Rent", "Flat share"),
                "127.0.0.1",
                "JUnit");

        assertThat(created.id()).isEqualTo(benId);
        assertThat(created.accountName()).isEqualTo("CHIDERA EZE");
        assertThat(created.maskedAccountNumber()).isEqualTo("******6789");

        BeneficiaryEntity stored = new BeneficiaryEntity(
                userId, "058", "GTBank", "0123456789", "CHIDERA EZE", "Rent", "Flat share", null);
        setId(stored, benId);
        when(beneficiaryRepository.findAllByUserIdAndStatusNotOrderByCreatedAtDesc(
                        userId, BeneficiaryStatus.DELETED))
                .thenReturn(List.of(stored));

        List<BeneficiaryResponse> listed = service.listBeneficiaries(userId);
        assertThat(listed).hasSize(1);
        assertThat(listed.getFirst().maskedAccountNumber()).isEqualTo("******6789");
        assertThat(listed.getFirst().accountNumber()).isNull();
    }

    @Test
    void updateBeneficiaryRejectsDeletedStatusTransition() throws Exception {
        UUID benId = UUID.randomUUID();
        BeneficiaryEntity stored = new BeneficiaryEntity(
                userId, "058", "GTBank", "0123456789", "CHIDERA EZE", "Rent", null, null);
        setId(stored, benId);

        when(beneficiaryRepository.findByIdAndUserIdAndStatusNot(
                        benId, userId, BeneficiaryStatus.DELETED))
                .thenReturn(Optional.of(stored));

        assertThatThrownBy(() -> service.updateBeneficiary(
                        userId,
                        benId,
                        new UpdateBeneficiaryRequest(null, null, BeneficiaryStatus.DELETED),
                        "127.0.0.1",
                        "JUnit"))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("delete endpoint");
    }

    private static void setId(Object target, UUID id) throws Exception {
        Field idField = target.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(target, id);
    }
}
