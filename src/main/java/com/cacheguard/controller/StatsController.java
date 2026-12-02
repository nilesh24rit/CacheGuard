package com.cacheguard.controller;

import com.cacheguard.service.RiskService;
import com.cacheguard.service.RedisTopologyService;
import com.cacheguard.service.StatsService;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Read-only monitoring endpoint for gateway operators.
 *
 * <p>Returns the Redis-backed request/block/flag counters together
 * with the current size of the risk hotlist (ZCARD).</p>
 */
@RestController
@RequestMapping("/api")
public class StatsController {

    private final StatsService statsService;
    private final RiskService riskService;
    private final RedisTopologyService redisTopologyService;

    public StatsController(StatsService statsService, RiskService riskService, RedisTopologyService redisTopologyService) {
        this.statsService = statsService;
        this.riskService = riskService;
        this.redisTopologyService = redisTopologyService;
    }

    /**
     * Snapshot of the operational counters.
     *
     * @return JSON with totalRequests, blockedCount, flaggedCount, hotlistSize
     */
    @GetMapping("/stats")
    public ResponseEntity<Map<String, Object>> getStats() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("totalRequests", statsService.getTotalRequests());
        body.put("blockedCount", statsService.getBlockedRequests());
        body.put("rateLimitedCount", statsService.getRateLimitedRequests());
        body.put("riskBlockedCount", statsService.getRiskBlockedRequests());
        body.put("flaggedCount", statsService.getFlaggedLogins());
        body.put("hotlistSize", riskService.getHotlistSize());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/redis/topology")
    public ResponseEntity<Map<String, Object>> getRedisTopology() {
        return ResponseEntity.ok(redisTopologyService.snapshot());
    }
}
