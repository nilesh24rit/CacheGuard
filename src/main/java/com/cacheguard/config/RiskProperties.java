package com.cacheguard.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Externalised configuration for the risk-scoring subsystem.
 *
 * <p>All values live under the {@code cacheguard.risk} prefix in
 * {@code application.yml}. The two score thresholds are read by the
 * login risk gate in
 * {@link com.cacheguard.controller.AuthController}.</p>
 */
@ConfigurationProperties(prefix = "cacheguard.risk")
@Validated
public record RiskProperties(
        /** Distinct devices (HLL count) above which device-spike points are awarded. */
        @Min(0) int deviceCountThreshold,
        /** Score at or above which a CAPTCHA challenge is required. */
        @DecimalMin("0.0") double allowScoreMax,
        /** Score at or above which the attempt is blocked outright with 403. */
        @DecimalMin("0.0") double captchaScoreMax,
        @DecimalMin("0.0") double deviceSpikePoints,
        @DecimalMin("0.0") double repeatedCredentialPoints
) {
    @AssertTrue(message = "cacheguard.risk.allowScoreMax must be lower than captchaScoreMax")
    public boolean hasOrderedThresholds() {
        return allowScoreMax < captchaScoreMax;
    }
}
