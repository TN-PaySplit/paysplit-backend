package com.paysplit.destination.api;

import com.paysplit.common.security.RequiresActiveSalaryAccount;
import com.paysplit.common.security.RequiresKycApproved;
import com.paysplit.destination.api.DestinationDtos.BankDto;
import com.paysplit.destination.api.DestinationDtos.ResolveBankAccountRequest;
import com.paysplit.destination.api.DestinationDtos.ResolveBankAccountResponse;
import com.paysplit.destination.application.BankDirectoryService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/banks")
public class BankDirectoryController {

    private final BankDirectoryService bankDirectoryService;

    public BankDirectoryController(BankDirectoryService bankDirectoryService) {
        this.bankDirectoryService = bankDirectoryService;
    }

    @GetMapping
    public List<BankDto> listBanks(
            @RequestParam(name = "country", defaultValue = "NG") String country) {
        return bankDirectoryService.listBanks(country);
    }

    @PostMapping("/resolve")
    @RequiresKycApproved
    @RequiresActiveSalaryAccount
    public ResolveBankAccountResponse resolveBankAccount(
            @Valid @RequestBody ResolveBankAccountRequest request) {
        return bankDirectoryService.resolveBankAccount(
                request.bankCode(), request.accountNumber());
    }
}
