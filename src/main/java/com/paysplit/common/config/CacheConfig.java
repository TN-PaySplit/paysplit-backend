package com.paysplit.common.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableCaching
public class CacheConfig {

    public static final String CACHE_BANKS = "banks";
    public static final String CACHE_NUBAN_LOOKUP = "nuban_lookup";
    public static final String CACHE_REGION_CONFIG = "region_config";

    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager manager =
                new CaffeineCacheManager(CACHE_BANKS, CACHE_NUBAN_LOOKUP, CACHE_REGION_CONFIG);
        manager.setCaffeine(
                Caffeine.newBuilder().maximumSize(500).expireAfterWrite(Duration.ofHours(1)));
        return manager;
    }
}
