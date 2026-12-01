package com.cacheguard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.cacheguard.model.LoginRequest;
import com.cacheguard.model.LoginResult;
import com.cacheguard.service.DemoAuthenticationService;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@EnabledIf("com.cacheguard.TestRedisConfig#isRedisAvailable")
class LoginFlowIntegrationTest {

    private static final String USERNAME = "synthetic-" + UUID.randomUUID().toString().replace("-", "");
    private static final String PASSWORD = "synthetic-success-credential";

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", TestRedisConfig::redisHost);
        registry.add("spring.data.redis.port", TestRedisConfig::redisPort);
    }

    @Autowired private TestRestTemplate http;
    @Autowired private StringRedisTemplate redis;
    @MockitoBean private DemoAuthenticationService authentication;

    @Test
    void successfulSyntheticLoginPersistsOnlyASuccessEvent() {
        when(authentication.authenticate(USERNAME, PASSWORD)).thenReturn(true);
        LoginRequest request = new LoginRequest(USERNAME, PASSWORD, "192.0.2.77", "synthetic-device-77");

        ResponseEntity<LoginResult> response = http.postForEntity("/api/login", request, LoginResult.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().success()).isTrue();
        assertThat(response.getBody().requiresCaptcha()).isFalse();

        ResponseEntity<Map<String, Object>> historyResponse = http.exchange(
                "/api/events/{username}", HttpMethod.GET, HttpEntity.EMPTY,
                new ParameterizedTypeReference<>() {}, USERNAME);
        assertThat(historyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        Map<?, ?> history = historyResponse.getBody();
        assertThat(history).isNotNull();
        assertThat(history.get("count")).isEqualTo(1);
        var events = (List<?>) history.get("events");
        assertThat(events).hasSize(1);
        Map<?, ?> event = (Map<?, ?>) events.get(0);
        assertThat(event.get("result")).isEqualTo("true");
        assertThat(event.get("ip")).isEqualTo("192.0.2.77");
        assertThat(event.get("deviceId")).isEqualTo("synthetic-device-77");

        ResponseEntity<Map<String, Object>> riskResponse = http.exchange(
                "/api/risk/{username}", HttpMethod.GET, HttpEntity.EMPTY,
                new ParameterizedTypeReference<>() {}, USERNAME);
        assertThat(riskResponse.getBody())
                .containsEntry("score", 0.0)
                .containsEntry("classification", "LOW");
    }

    @AfterEach
    void removeSyntheticAccountData() {
        redis.delete("login:stream:" + USERNAME);
        redis.delete("devices:hll:" + USERNAME);
        redis.delete("worker:lastid:" + USERNAME);
        redis.opsForSet().remove("active:usernames", USERNAME);
        redis.opsForZSet().remove("risk:hotlist", USERNAME);
    }
}
