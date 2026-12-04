package com.paysplit.kyc.application;

import com.paysplit.kyc.domain.VerificationProvider;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Routes verification workflows to the regional VerificationProvider implementation
 * based on user operating region (e.g., NG -> Dojah, others -> INTL adapter).
 */
@Component
public class RegionRouter {

    private final Map<String, VerificationProvider> providersByRegion;

    public RegionRouter(List<VerificationProvider> providers) {
        this.providersByRegion = providers.stream()
                .collect(Collectors.toUnmodifiableMap(
                        p -> p.regionCode().toUpperCase(Locale.ROOT), Function.identity()));
    }

    public VerificationProvider resolveForCountryOrRegion(String code) {
        String normalized = code == null ? "NG" : code.trim().toUpperCase(Locale.ROOT);
        String key = "NG".equals(normalized) ? "NG" : "INTL";
        VerificationProvider provider = providersByRegion.get(key);
        if (provider == null) {
            throw new IllegalStateException("No VerificationProvider registered for region " + key);
        }
        return provider;
    }
}
