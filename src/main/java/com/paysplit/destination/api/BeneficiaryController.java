package com.paysplit.destination.api;

import com.paysplit.common.security.RequiresActiveSalaryAccount;
import com.paysplit.common.security.RequiresKycApproved;
import com.paysplit.destination.api.DestinationDtos.BeneficiaryResponse;
import com.paysplit.destination.api.DestinationDtos.CreateBeneficiaryRequest;
import com.paysplit.destination.api.DestinationDtos.UpdateBeneficiaryRequest;
import com.paysplit.destination.application.BeneficiaryService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/beneficiaries")
@RequiresKycApproved
@RequiresActiveSalaryAccount
public class BeneficiaryController {

    private final BeneficiaryService beneficiaryService;

    public BeneficiaryController(BeneficiaryService beneficiaryService) {
        this.beneficiaryService = beneficiaryService;
    }

    @GetMapping
    public List<BeneficiaryResponse> listBeneficiaries(@AuthenticationPrincipal Jwt jwt) {
        return beneficiaryService.listBeneficiaries(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BeneficiaryResponse createBeneficiary(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateBeneficiaryRequest request,
            HttpServletRequest httpRequest) {
        return beneficiaryService.createBeneficiary(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @GetMapping("/{beneficiaryId}")
    public BeneficiaryResponse getBeneficiary(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID beneficiaryId) {
        return beneficiaryService.getBeneficiary(UUID.fromString(jwt.getSubject()), beneficiaryId);
    }

    @PatchMapping("/{beneficiaryId}")
    public BeneficiaryResponse updateBeneficiary(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID beneficiaryId,
            @Valid @RequestBody UpdateBeneficiaryRequest request,
            HttpServletRequest httpRequest) {
        return beneficiaryService.updateBeneficiary(
                UUID.fromString(jwt.getSubject()),
                beneficiaryId,
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @DeleteMapping("/{beneficiaryId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBeneficiary(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID beneficiaryId,
            HttpServletRequest httpRequest) {
        beneficiaryService.deleteBeneficiary(
                UUID.fromString(jwt.getSubject()),
                beneficiaryId,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
