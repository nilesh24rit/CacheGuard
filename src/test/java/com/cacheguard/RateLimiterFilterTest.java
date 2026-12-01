package com.cacheguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cacheguard.config.RateLimitProperties;
import com.cacheguard.model.RateLimitResult;
import com.cacheguard.filter.RateLimiterFilter;
import com.cacheguard.service.RateLimiterService;
import com.cacheguard.service.StatsService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockFilterChain;

class RateLimiterFilterTest {

    @Test
    void trustedProxyConfigurationRejectsHostnames() {
        assertThatThrownBy(() -> new RateLimitProperties(12, 30, List.of("proxy.example")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private RateLimiterService limiter;
    private RateLimiterFilter filter;
    private StatsService stats;

    @BeforeEach
    void setUp() {
        limiter = mock(RateLimiterService.class);
        stats = mock(StatsService.class);
        filter = new RateLimiterFilter(limiter, stats,
                new RateLimitProperties(12, 30, List.of()));
    }

    @Test
    void ignoresForwardedAddressFromUntrustedPeer() throws Exception {
        var request = request("/api/events/alice", "192.0.2.10", "203.0.113.15");
        when(limiter.isAllowed("192.0.2.10", "/api/events/{username}", 12, 30))
                .thenReturn(new RateLimitResult(true, 1));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        verify(limiter).isAllowed("192.0.2.10", "/api/events/{username}", 12, 30);
    }

    @Test
    void acceptsForwardedAddressOnlyFromConfiguredProxy() throws Exception {
        filter = new RateLimiterFilter(limiter, stats,
                new RateLimitProperties(12, 30, List.of("127.0.0.1")));
        var request = request("/api/risk/alice", "127.0.0.1", "203.0.113.15");
        when(limiter.isAllowed("203.0.113.15", "/api/risk/{username}", 12, 30))
                .thenReturn(new RateLimitResult(true, 1));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        verify(limiter).isAllowed("203.0.113.15", "/api/risk/{username}", 12, 30);
    }

    @Test
    void returns429WithRateLimitMetadata() throws Exception {
        var request = request("/api/health", "127.0.0.1", null);
        when(limiter.isAllowed(anyString(), eq("/api/health"), eq(12), eq(30)))
                .thenReturn(new RateLimitResult(false, 13));
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("X-RateLimit-Limit")).isEqualTo("12");
        assertThat(response.getHeader("X-RateLimit-Remaining")).isEqualTo("0");
        assertThat(response.getHeader("Retry-After")).isEqualTo("30");
    }

    @Test
    void failsClosedWhenRedisIsUnavailable() throws Exception {
        var request = request("/api/health", "127.0.0.1", null);
        when(limiter.isAllowed(anyString(), eq("/api/health"), eq(12), eq(30)))
                .thenThrow(new DataAccessResourceFailureException("unavailable"));
        var response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getContentAsString()).contains("rate_limiter_unavailable");
    }

    private static MockHttpServletRequest request(String path, String remote, String forwarded) {
        var request = new MockHttpServletRequest("GET", path);
        request.setRequestURI(path);
        request.setRemoteAddr(remote);
        if (forwarded != null) request.addHeader("X-Forwarded-For", forwarded);
        return request;
    }
}
