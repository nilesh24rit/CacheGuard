package com.cacheguard.config;

import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "cacheguard.rate-limit")
public record RateLimitProperties(
        @Min(1) int maxRequests,
        @Min(1) int windowSeconds,
        List<String> trustedProxies
) {
    public RateLimitProperties {
        trustedProxies = trustedProxies == null ? List.of() : List.copyOf(trustedProxies);
    }
}
