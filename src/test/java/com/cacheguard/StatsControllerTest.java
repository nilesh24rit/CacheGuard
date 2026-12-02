package com.cacheguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.cacheguard.controller.StatsController;
import com.cacheguard.service.RiskService;
import com.cacheguard.service.RedisTopologyService;
import com.cacheguard.service.StatsService;
import org.junit.jupiter.api.Test;

class StatsControllerTest {

    @Test
    void reportsAggregateAndDistinctBlockCounters() {
        StatsService stats = mock(StatsService.class);
        RiskService risk = mock(RiskService.class);
        when(stats.getTotalRequests()).thenReturn(80L);
        when(stats.getBlockedRequests()).thenReturn(12L);
        when(stats.getRateLimitedRequests()).thenReturn(9L);
        when(stats.getRiskBlockedRequests()).thenReturn(3L);
        when(stats.getFlaggedLogins()).thenReturn(4L);
        when(risk.getHotlistSize()).thenReturn(2L);

        var response = new StatsController(stats, risk, mock(RedisTopologyService.class)).getStats();

        assertThat(response.getBody())
                .containsEntry("totalRequests", 80L)
                .containsEntry("blockedCount", 12L)
                .containsEntry("rateLimitedCount", 9L)
                .containsEntry("riskBlockedCount", 3L)
                .containsEntry("flaggedCount", 4L)
                .containsEntry("hotlistSize", 2L);
    }
}
