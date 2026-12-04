package com.paysplit.destination.api;

import com.paysplit.common.security.RequiresActiveSalaryAccount;
import com.paysplit.common.security.RequiresKycApproved;
import com.paysplit.destination.api.DestinationDtos.CreateWalletRequest;
import com.paysplit.destination.api.DestinationDtos.MoveToSalaryRequest;
import com.paysplit.destination.api.DestinationDtos.MoveToSalaryResponse;
import com.paysplit.destination.api.DestinationDtos.UpdateWalletRequest;
import com.paysplit.destination.api.DestinationDtos.WalletActivityPageResponse;
import com.paysplit.destination.api.DestinationDtos.WalletDetailResponse;
import com.paysplit.destination.api.DestinationDtos.WalletSummaryResponse;
import com.paysplit.destination.application.WalletService;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/wallets")
@RequiresKycApproved
@RequiresActiveSalaryAccount
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping
    public List<WalletSummaryResponse> listWallets(@AuthenticationPrincipal Jwt jwt) {
        return walletService.listWallets(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WalletSummaryResponse createWallet(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateWalletRequest request,
            HttpServletRequest httpRequest) {
        return walletService.createWallet(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @GetMapping("/activity")
    public WalletActivityPageResponse listAllActivity(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "direction", required = false) String direction,
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size) {
        return walletService.getActivity(
                UUID.fromString(jwt.getSubject()), null, direction, search, page, size);
    }

    @GetMapping("/{walletId}")
    public WalletDetailResponse getWalletDetail(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID walletId) {
        return walletService.getWalletDetail(UUID.fromString(jwt.getSubject()), walletId);
    }

    @GetMapping("/{walletId}/activity")
    public WalletActivityPageResponse listWalletActivity(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID walletId,
            @RequestParam(name = "direction", required = false) String direction,
            @RequestParam(name = "search", required = false) String search,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size) {
        return walletService.getActivity(
                UUID.fromString(jwt.getSubject()), walletId, direction, search, page, size);
    }

    @PatchMapping("/{walletId}")
    public WalletDetailResponse updateWallet(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID walletId,
            @Valid @RequestBody UpdateWalletRequest request,
            HttpServletRequest httpRequest) {
        return walletService.updateWallet(
                UUID.fromString(jwt.getSubject()),
                walletId,
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @DeleteMapping("/{walletId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteWallet(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID walletId,
            HttpServletRequest httpRequest) {
        walletService.deleteWallet(
                UUID.fromString(jwt.getSubject()),
                walletId,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PostMapping("/{walletId}/move-to-salary")
    public MoveToSalaryResponse moveToSalary(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID walletId,
            @Valid @RequestBody MoveToSalaryRequest request,
            HttpServletRequest httpRequest) {
        return walletService.moveToSalary(
                UUID.fromString(jwt.getSubject()),
                walletId,
                request,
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
