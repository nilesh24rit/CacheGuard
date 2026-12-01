# Risk classification

CacheGuard accumulates numeric risk points. The existing login gates define two score boundaries in `cacheguard.risk`:

- `allowScoreMax` (30 by default): scores at or above this value require a CAPTCHA challenge.
- `captchaScoreMax` (60 by default): scores at or above this value are blocked.

The API and dashboard use those same configured values to label scores:

| Classification | Score range | Existing login behavior |
| --- | --- | --- |
| LOW | Below `allowScoreMax` | Normal credential check |
| MEDIUM | `allowScoreMax` through below `captchaScoreMax` | CAPTCHA challenge |
| HIGH | At or above `captchaScoreMax` | Login blocked |

The boundaries are configuration-driven; the classification does not add separate thresholds. There is no configured boundary for a distinct CRITICAL level, so CacheGuard does not report one.
