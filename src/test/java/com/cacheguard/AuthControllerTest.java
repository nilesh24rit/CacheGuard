package com.cacheguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cacheguard.config.RiskProperties;
import com.cacheguard.controller.AuthController;
import com.cacheguard.model.LoginRequest;
import com.cacheguard.model.LoginResult;
import com.cacheguard.service.DemoAuthenticationService;
import com.cacheguard.service.LoginEventService;
import com.cacheguard.service.RiskService;
import com.cacheguard.service.StatsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class AuthControllerTest {

    private LoginEventService events;
    private RiskService risk;
    private StatsService stats;
    private AuthController controller;

    @BeforeEach
    void setUp() {
        events = mock(LoginEventService.class);
        risk = mock(RiskService.class);
        stats = mock(StatsService.class);
        controller = new AuthController(events, new DemoAuthenticationService(), risk,
                new RiskProperties(3, 30.0, 60.0, 25.0, 15.0), stats);
    }

    @Test
    void successfulDemoLoginRecordsOnlyTheAttempt() {
        when(risk.getRiskScore("alice")).thenReturn(0.0);
        LoginRequest request = request("alice", "password123");

        ResponseEntity<?> response = controller.login(request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isInstanceOf(LoginResult.class);
        LoginResult result = (LoginResult) response.getBody();
        assertThat(result.success()).isTrue();
        assertThat(result.requiresCaptcha()).isFalse();
        verify(events).recordAttempt(request, true);
    }

    @Test
    void invalidDemoCredentialsAreRecordedAsFailedAttempts() {
        when(risk.getRiskScore("alice")).thenReturn(0.0);
        LoginRequest request = request("alice", "incorrect-demo-value");

        LoginResult result = (LoginResult) controller.login(request).getBody();

        assertThat(result.success()).isFalse();
        assertThat(result.message()).isEqualTo("Invalid credentials");
        verify(events).recordAttempt(request, false);
    }

    @Test
    void challengeThresholdReturnsUnverifiedChallengeWithoutCheckingCredentials() {
        when(risk.getRiskScore("alice")).thenReturn(30.0);

        ResponseEntity<?> response = controller.login(request("alice", "incorrect-demo-value"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(((LoginResult) response.getBody()).requiresCaptcha()).isTrue();
        verify(stats).incrementFlaggedLogins();
        verify(events, never()).recordAttempt(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void blockThresholdReturnsForbiddenAndCountsRiskBlock() {
        when(risk.getRiskScore("alice")).thenReturn(60.0);

        ResponseEntity<?> response = controller.login(request("alice", "incorrect-demo-value"));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(stats).incrementRiskBlockedRequests();
        verify(events, never()).recordAttempt(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    private static LoginRequest request(String username, String password) {
        return new LoginRequest(username, password, "192.0.2.20", "test-device");
    }
}
