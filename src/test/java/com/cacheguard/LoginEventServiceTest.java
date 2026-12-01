package com.cacheguard;

import static org.assertj.core.api.Assertions.assertThat;

import com.cacheguard.model.LoginRequest;
import com.cacheguard.service.LoginEventService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@EnabledIf("com.cacheguard.TestRedisConfig#isRedisAvailable")
class LoginEventServiceTest {

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", TestRedisConfig::redisHost);
        registry.add("spring.data.redis.port", TestRedisConfig::redisPort);
    }

    @Autowired private LoginEventService loginEventService;
    @Autowired private StringRedisTemplate redisTemplate;

    @Test
    void storesTheApproximateDeviceCountWithEachHistoricalEvent() {
        String username = "test-" + UUID.randomUUID();
        LoginRequest first = new LoginRequest(username, "guess-one", "192.0.2.1", "device-one");
        LoginRequest second = new LoginRequest(username, "guess-one", "192.0.2.2", "device-two");
        String streamKey = "login:stream:" + username;
        String devicesKey = "devices:hll:" + username;
        try {
            loginEventService.recordAttempt(first, false);
            loginEventService.recordAttempt(second, false);

            var events = redisTemplate.<String, String>opsForStream().range(streamKey, Range.unbounded());
            assertThat(events).hasSize(2);
            assertThat(events.get(0).getValue().get("deviceCount")).isEqualTo("1");
            assertThat(events.get(1).getValue().get("deviceCount")).isEqualTo("2");
            assertThat(events.get(0).getValue().get("knownCredential")).isEqualTo("false");
            assertThat(events.get(1).getValue().get("knownCredential")).isEqualTo("true");
            assertThat(loginEventService.getRecentEvents(username, 1))
                    .singleElement()
                    .satisfies(event -> assertThat(event.get("deviceId")).isEqualTo("device-two"));
        } finally {
            redisTemplate.delete(streamKey);
            redisTemplate.delete(devicesKey);
            redisTemplate.opsForSet().remove("active:usernames", username);
        }
    }

    @Test
    void bloomCommandFailureStillRecordsEventAndDeviceTelemetry() {
        String username = "test-" + UUID.randomUUID();
        String streamKey = "login:stream:" + username;
        String devicesKey = "devices:hll:" + username;
        String bloomKey = "creds:bloom:attempts";
        try {
            // A string at the Bloom key makes BF.ADD return WRONGTYPE in Redis Stack.
            redisTemplate.opsForValue().set(bloomKey, "wrong-type");

            loginEventService.recordAttempt(
                    new LoginRequest(username, "synthetic-value", "192.0.2.3", "device-a"), false);

            var events = redisTemplate.<String, String>opsForStream().range(streamKey, Range.unbounded());
            assertThat(events).hasSize(1);
            assertThat(events.get(0).getValue().get("knownCredential")).isEqualTo("false");
            assertThat(events.get(0).getValue().get("deviceCount")).isEqualTo("1");
        } finally {
            redisTemplate.delete(bloomKey);
            redisTemplate.delete(streamKey);
            redisTemplate.delete(devicesKey);
            redisTemplate.opsForSet().remove("active:usernames", username);
        }
    }
}
