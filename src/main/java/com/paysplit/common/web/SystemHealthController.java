package com.paysplit.common.web;

import java.time.Instant;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/system")
public class SystemHealthController {

    public record SystemHealthResponse(String status, String service, Instant timestamp) {}

    @GetMapping("/health")
    public SystemHealthResponse health() {
        return new SystemHealthResponse("UP", "paysplit-backend", Instant.now());
    }
}
