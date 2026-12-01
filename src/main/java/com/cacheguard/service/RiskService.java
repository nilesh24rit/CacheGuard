package com.cacheguard.service;

import com.cacheguard.config.RiskProperties;
import com.cacheguard.model.RiskClassification;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.scripting.support.ResourceScriptSource;
import org.springframework.stereotype.Service;

/**
 * Manages per-user risk scores stored in a Redis sorted set.
 *
 * <p>Each username is a member of the {@code risk:hotlist} sorted set.
 * The score represents an accumulated risk value – higher is riskier.
 * {@link #updateRiskScore} increments the score via ZINCRBY and
 * {@link #getRiskScore} reads the current value via ZSCORE.</p>
 */
@Service
public class RiskService {

    private static final String RISK_HOTLIST_KEY = "risk:hotlist";

    private final StringRedisTemplate redisTemplate;
    private final RedisScript<String> scoreEventOnceScript;
    private final RiskProperties riskProperties;

    public RiskService(StringRedisTemplate redisTemplate, RiskProperties riskProperties) {
        this.redisTemplate = redisTemplate;
        this.riskProperties = riskProperties;
        DefaultRedisScript<String> script = new DefaultRedisScript<>();
        script.setScriptSource(new ResourceScriptSource(
                new ClassPathResource("scripts/score_event_once.lua")));
        script.setResultType(String.class);
        this.scoreEventOnceScript = script;
    }

    /**
     * Increment the risk score for the given user.
     *
     * @param username target user
     * @param points   delta to add (positive increases risk)
     * @return the new score after increment
     */
    public double updateRiskScore(String username, double points) {
        Double newScore = redisTemplate.opsForZSet().incrementScore(
                RISK_HOTLIST_KEY, username, points);
        return newScore != null ? newScore : 0.0;
    }

    /** Awards points and advances the stream cursor exactly once in one Redis script. */
    public double scoreEventOnce(String username, String cursorKey, String streamId, double points) {
        String score = redisTemplate.execute(
                scoreEventOnceScript,
                List.of(RISK_HOTLIST_KEY, cursorKey),
                username, streamId, Double.toString(points));
        return score == null ? getRiskScore(username) : Double.parseDouble(score);
    }

    /**
     * Fetch the current risk score for a user.
     *
     * @param username target user
     * @return the score, or 0.0 if the user has no entry
     */
    public double getRiskScore(String username) {
        Double score = redisTemplate.opsForZSet().score(RISK_HOTLIST_KEY, username);
        return score != null ? score : 0.0;
    }

    /** Classify a score using the same configured boundaries as the login risk gate. */
    public RiskClassification classifyRisk(double score) {
        return RiskClassification.fromScore(score, riskProperties);
    }

    /**
     * Return the top N riskiest usernames with their scores,
     * ordered from highest score to lowest.
     *
     * @param top number of entries to retrieve; zero or fewer yields an
     *            empty list (a negative end index would otherwise widen
     *            the ZREVRANGE window instead of shrinking it)
     * @return ordered list of username-to-score mappings
     */
    public List<Map<String, Object>> getTopRiskyUsers(long top) {
        if (top <= 0) {
            return List.of();
        }
        var entries = redisTemplate.opsForZSet().reverseRangeWithScores(
                RISK_HOTLIST_KEY, 0, top - 1);
        if (entries == null) {
            return List.of();
        }

        return entries.stream()
                .map(entry -> {
                    Map<String, Object> map = new LinkedHashMap<>();
                    map.put("username", entry.getValue());
                    map.put("score", entry.getScore());
                    map.put("classification", classifyRisk(entry.getScore() == null ? 0.0 : entry.getScore()));
                    return map;
                })
                .toList();
    }

    /**
     * Number of members currently in the hotlist (ZCARD).
     *
     * @return hotlist size, 0 when the key does not exist
     */
    public long getHotlistSize() {
        Long size = redisTemplate.opsForZSet().zCard(RISK_HOTLIST_KEY);
        return size != null ? size : 0L;
    }
}
