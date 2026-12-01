package com.cacheguard.filter;

import com.cacheguard.config.RateLimitProperties;
import com.cacheguard.model.RateLimitResult;
import com.cacheguard.service.RateLimiterService;
import com.cacheguard.service.StatsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class RateLimiterFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/";

    private final RateLimiterService rateLimiterService;
    private final StatsService statsService;
    private final RateLimitProperties properties;

    public RateLimiterFilter(RateLimiterService rateLimiterService,
                             StatsService statsService,
                             RateLimitProperties properties) {
        this.rateLimiterService = rateLimiterService;
        this.statsService = statsService;
        this.properties = properties;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String path = request.getRequestURI();
        if (!path.equals("/api") && !path.startsWith(API_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            statsService.incrementTotalRequests();
            RateLimitResult result = rateLimiterService.isAllowed(
                    resolveClientIp(request), endpointBucket(path),
                    properties.maxRequests(), properties.windowSeconds());
            setRateLimitHeaders(response, result.count());
            if (!result.allowed()) {
                statsService.incrementRateLimitedRequests();
                response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.getWriter().write("{\"error\":\"rate_limit_exceeded\",\"message\":\"Too many requests\"}");
                return;
            }
        } catch (DataAccessException ex) {
            response.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            response.getWriter().write("{\"error\":\"rate_limiter_unavailable\",\"message\":\"Request protection is temporarily unavailable\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void setRateLimitHeaders(HttpServletResponse response, long count) {
        long remaining = Math.max(0L, properties.maxRequests() - count);
        response.setHeader("X-RateLimit-Limit", Integer.toString(properties.maxRequests()));
        response.setHeader("X-RateLimit-Remaining", Long.toString(remaining));
        response.setHeader("X-RateLimit-Window", Integer.toString(properties.windowSeconds()));
        if (remaining == 0) {
            response.setHeader("Retry-After", Integer.toString(properties.windowSeconds()));
        }
    }

    private String resolveClientIp(HttpServletRequest request) {
        String remoteAddress = request.getRemoteAddr();
        if (!properties.trustedProxies().contains(remoteAddress)) {
            return remoteAddress;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded == null || forwarded.length() > 256) {
            return remoteAddress;
        }
        String candidate = forwarded.split(",", 2)[0].trim();
        return isIpAddress(candidate) ? candidate : remoteAddress;
    }

    private static String endpointBucket(String path) {
        if (path.equals("/api/login")) return "/api/login";
        if (path.equals("/api/health")) return "/api/health";
        if (path.equals("/api/stats")) return "/api/stats";
        if (path.equals("/api/hotlist")) return "/api/hotlist";
        if (path.startsWith("/api/risk/")) return "/api/risk/{username}";
        if (path.startsWith("/api/events/")) return "/api/events/{username}";
        return "/api/other";
    }

    private static boolean isIpAddress(String value) {
        if (value.isEmpty() || value.length() > 45 || value.contains("%")) return false;
        if (value.indexOf(':') >= 0) {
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
