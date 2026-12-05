package com.paysplit.split.api;

import com.paysplit.common.security.RequiresActiveSalaryAccount;
import com.paysplit.common.security.RequiresKycApproved;
import com.paysplit.split.api.SplitDtos.CreateSplitRuleRequest;
import com.paysplit.split.api.SplitDtos.SplitRuleResponse;
import com.paysplit.split.api.SplitDtos.SplitRulesOverviewResponse;
import com.paysplit.split.api.SplitDtos.UpdateSplitRuleRequest;
import com.paysplit.split.api.SplitDtos.UpdateSplitRuleStatusRequest;
import com.paysplit.split.application.SplitRuleService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/split-rules")
@RequiresKycApproved
@RequiresActiveSalaryAccount
public class SplitRuleController {

    private final SplitRuleService splitRuleService;

    public SplitRuleController(SplitRuleService splitRuleService) {
        this.splitRuleService = splitRuleService;
    }

    @GetMapping
    public SplitRulesOverviewResponse getSplitRulesOverview(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "status", required = false) String status,
            @RequestParam(name = "search", required = false) String search) {
        return splitRuleService.getRulesOverview(UUID.fromString(jwt.getSubject()), status, search);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SplitRuleResponse createRule(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateSplitRuleRequest request,
            HttpServletRequest httpRequest) {
        return splitRuleService.createRule(
                UUID.fromString(jwt.getSubject()),
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PatchMapping("/{ruleId}")
    public SplitRuleResponse updateRule(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID ruleId,
            @Valid @RequestBody UpdateSplitRuleRequest request,
            HttpServletRequest httpRequest) {
        return splitRuleService.updateRule(
                UUID.fromString(jwt.getSubject()),
                ruleId,
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @PatchMapping("/{ruleId}/status")
    public SplitRuleResponse updateRuleStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID ruleId,
            @Valid @RequestBody UpdateSplitRuleStatusRequest request,
            HttpServletRequest httpRequest) {
        return splitRuleService.updateRuleStatus(
                UUID.fromString(jwt.getSubject()),
                ruleId,
                request,
                clientIp(httpRequest),
                httpRequest.getHeader("User-Agent"));
    }

    @DeleteMapping("/{ruleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRule(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID ruleId,
            HttpServletRequest httpRequest) {
        splitRuleService.deleteRule(
                UUID.fromString(jwt.getSubject()),
                ruleId,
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
