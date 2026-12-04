package com.paysplit.account.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "salary_accounts")
public class SalaryAccountEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, unique = true)
    private UUID userId;

    @Column(name = "provider_name", nullable = false, length = 32)
    private String providerName;

    @Column(name = "provider_customer_code", nullable = false, length = 128)
    private String providerCustomerCode;

    @Column(name = "provider_account_id", nullable = false, length = 128)
    private String providerAccountId;

    @Column(name = "bank_name", nullable = false, length = 120)
    private String bankName;

    @Column(name = "account_number", nullable = false, unique = true, length = 32)
    private String accountNumber;

    @Column(name = "account_name", nullable = false, length = 200)
    private String accountName;

    @Column(name = "currency_code", nullable = false, length = 3)
    private String currencyCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private SalaryAccountStatus status;

    @Column(name = "employer_name", length = 150)
    private String employerName;

    @Column(name = "expected_salary_minor")
    private Long expectedSalaryMinor;

    @Column(name = "expected_salary_day")
    private Short expectedSalaryDay;

    @Column(name = "provisioned_at")
    private Instant provisionedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected SalaryAccountEntity() {}

    public SalaryAccountEntity(
            UUID userId,
            String providerName,
            String providerCustomerCode,
            String providerAccountId,
            String bankName,
            String accountNumber,
            String accountName,
            String currencyCode,
            SalaryAccountStatus status) {
        Instant now = Instant.now();
        this.userId = userId;
        this.providerName = providerName;
        this.providerCustomerCode = providerCustomerCode;
        this.providerAccountId = providerAccountId;
        this.bankName = bankName;
        this.accountNumber = accountNumber;
        this.accountName = accountName;
        this.currencyCode = currencyCode;
        this.status = status;
        this.provisionedAt = status == SalaryAccountStatus.ACTIVE ? now : null;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getProviderName() {
        return providerName;
    }

    public String getProviderCustomerCode() {
        return providerCustomerCode;
    }

    public String getProviderAccountId() {
        return providerAccountId;
    }

    public String getBankName() {
        return bankName;
    }

    public String getAccountNumber() {
        return accountNumber;
    }

    public String getAccountName() {
        return accountName;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public SalaryAccountStatus getStatus() {
        return status;
    }

    public String getEmployerName() {
        return employerName;
    }

    public Long getExpectedSalaryMinor() {
        return expectedSalaryMinor;
    }

    public Short getExpectedSalaryDay() {
        return expectedSalaryDay;
    }

    public Instant getProvisionedAt() {
        return provisionedAt;
    }

    public void updateSchedule(String employerName, Long expectedSalaryMinor, Short expectedSalaryDay) {
        this.employerName = employerName;
        this.expectedSalaryMinor = expectedSalaryMinor;
        this.expectedSalaryDay = expectedSalaryDay;
        this.updatedAt = Instant.now();
    }
}
