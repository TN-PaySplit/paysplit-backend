package com.paysplit.dashboard.api;

import com.paysplit.dashboard.api.DashboardDtos.DashboardSummaryResponse;
import com.paysplit.dashboard.application.DashboardService;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    @GetMapping("/summary")
    public DashboardSummaryResponse getSummary(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "months", defaultValue = "6") int months) {
        return dashboardService.getSummary(UUID.fromString(jwt.getSubject()), months);
    }
}
