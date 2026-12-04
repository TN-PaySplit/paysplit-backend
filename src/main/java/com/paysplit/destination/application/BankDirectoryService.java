package com.paysplit.destination.application;

import com.paysplit.account.domain.PaymentProvider;
import com.paysplit.account.domain.PaymentProvider.BankInfo;
import com.paysplit.account.domain.PaymentProvider.ResolvedAccount;
import com.paysplit.common.config.CacheConfig;
import com.paysplit.common.web.ApiException;
import com.paysplit.destination.api.DestinationDtos.BankDto;
import com.paysplit.destination.api.DestinationDtos.ResolveBankAccountResponse;
import java.util.List;
import java.util.Locale;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class BankDirectoryService {

    private final PaymentProvider paymentProvider;

    public BankDirectoryService(PaymentProvider paymentProvider) {
        this.paymentProvider = paymentProvider;
    }

    @Cacheable(
            value = CacheConfig.CACHE_BANKS,
            key = "#countryCode == null ? 'NG' : #countryCode.trim().toUpperCase()")
    public List<BankDto> listBanks(String countryCode) {
        String normalizedCountry = (countryCode == null || countryCode.isBlank())
                ? "NG"
                : countryCode.trim().toUpperCase(Locale.ROOT);
        List<BankInfo> banks = paymentProvider.listBanks(normalizedCountry);
        return banks.stream()
                .map(bank -> new BankDto(bank.code(), bank.name(), bank.slug()))
                .toList();
    }

    @Cacheable(
            value = CacheConfig.CACHE_NUBAN_LOOKUP,
            key = "#bankCode.trim() + ':' + #accountNumber.trim()")
    public ResolveBankAccountResponse resolveBankAccount(String bankCode, String accountNumber) {
        String cleanBankCode = bankCode == null ? "" : bankCode.trim();
        String cleanAccountNumber = accountNumber == null ? "" : accountNumber.trim();
        if (cleanBankCode.isEmpty() || !cleanAccountNumber.matches("^\\d{10}$")) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_BANK_ACCOUNT",
                    "Bank code and 10-digit account number are required");
        }
        ResolvedAccount resolved = paymentProvider.resolveBankAccount(
                cleanBankCode, cleanAccountNumber);
        String bankName = listBanks("NG").stream()
                .filter(b -> b.code().equals(cleanBankCode))
                .map(BankDto::name)
                .findFirst()
                .orElse(cleanBankCode);
        return new ResolveBankAccountResponse(
                resolved.bankCode(),
                bankName,
                resolved.accountNumber(),
                resolved.accountName());
    }
}
