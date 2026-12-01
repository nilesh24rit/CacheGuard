package com.cacheguard.model;

import com.cacheguard.config.RiskProperties;

/** Risk labels aligned with the login challenge and block gates. */
public enum RiskClassification {
    LOW,
    MEDIUM,
    HIGH;

    public static RiskClassification fromScore(double score, RiskProperties properties) {
        if (score >= properties.captchaScoreMax()) {
            return HIGH;
        }
        if (score >= properties.allowScoreMax()) {
            return MEDIUM;
        }
        return LOW;
    }
}
