package com.paysplit.split.api;

import com.paysplit.common.security.RequiresActiveSalaryAccount;
import com.paysplit.common.security.RequiresKycApproved;
import com.paysplit.split.api.SplitDtos.RunNowPreviewResponse;
import com.paysplit.split.api.SplitDtos.RunNowRequest;
import com.paysplit.split.api.SplitDtos.SplitExecutionDetailResponse;
import com.paysplit.split.api.SplitDtos.SplitHistoryPageResponse;
import com.paysplit.split.application.SplitExecutionService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/splits")
@RequiresKycApproved
@RequiresActiveSalaryAccount
public class SplitExecutionController {

    private final SplitExecutionService splitExecutionService;

    public SplitExecutionController(SplitExecutionService splitExecutionService) {
        this.splitExecutionService = splitExecutionService;
    }

    @GetMapping("/run-now/preview")
    public RunNowPreviewResponse previewRunNow(@AuthenticationPrincipal Jwt jwt) {
        return splitExecutionService.previewRunNow(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/run-now")
    public SplitExecutionDetailResponse executeRunNow(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody(required = false) RunNowRequest request,
            HttpServletRequest httpRequest) {
        UUID depositId = request != null ? request.salaryDepositId() : null;
        return splitExecutionService.executeManualRunNow(
                UUID.fromString(jwt.getSubject()),
                depositId,
                idempotencyKey,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @GetMapping("/history")
    public SplitHistoryPageResponse listHistory(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "size", defaultValue = "10") int size) {
        return splitExecutionService.listHistory(
                UUID.fromString(jwt.getSubject()), status, page, size);
    }

    @GetMapping("/history/{executionId}")
    public SplitExecutionDetailResponse getExecutionDetail(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID executionId) {
        return splitExecutionService.getExecutionDetail(
                UUID.fromString(jwt.getSubject()), executionId);
    }

    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
