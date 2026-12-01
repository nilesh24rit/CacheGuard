package com.cacheguard.config;

import jakarta.validation.constraints.Min;
import java.net.InetAddress;
import java.net.UnknownHostException;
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
        for (String proxy : trustedProxies) {
            if (!isValidProxyAddress(proxy)) {
                throw new IllegalArgumentException("Trusted proxies must be literal IP addresses");
            }
        }
    }

    private static boolean isValidProxyAddress(String value) {
        if (value == null || value.isBlank() || value.length() > 45 || value.contains("%")) return false;
        if (value.contains(":")) {
            try {
                return InetAddress.getByName(value).getAddress().length == 16;
            } catch (UnknownHostException ex) {
                return false;
            }
        }
        String[] octets = value.split("\\.", -1);
        if (octets.length != 4) return false;
        for (String octet : octets) {
            if (octet.isEmpty() || octet.length() > 3 || !octet.chars().allMatch(Character::isDigit)) return false;
            try {
                if (Integer.parseInt(octet) > 255) return false;
            } catch (NumberFormatException ex) {
                return false;
            }
        }
        return true;
    }
}
