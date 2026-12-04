package com.paysplit.common.security;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.paysplit.common.web.ApiException;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class RateLimitService {

    private final Cache<String, Bucket> buckets = Caffeine.newBuilder()
            .maximumSize(10_000L)
            .expireAfterAccess(Duration.ofHours(1L))
            .build();

    public void checkOrThrow(String key, int capacity, Duration refillPeriod) {
        Bucket bucket = buckets.get(
                key,
                ignored -> Bucket.builder()
                        .addLimit(Bandwidth.builder()
                                .capacity(capacity)
                                .refillGreedy(capacity, refillPeriod)
                                .build())
                        .build());

        if (bucket != null && !bucket.tryConsume(1L)) {
            throw new ApiException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "RATE_LIMITED",
                    "Too many attempts. Please wait a moment and try again.");
        }
    }
}
