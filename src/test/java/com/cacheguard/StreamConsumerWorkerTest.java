package com.cacheguard;

import static org.assertj.core.api.Assertions.assertThat;

import com.cacheguard.model.LoginRequest;
import com.cacheguard.service.LoginEventService;
import com.cacheguard.service.RiskService;
import com.cacheguard.worker.StreamConsumerWorker;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest
@EnabledIf("com.cacheguard.TestRedisConfig#isRedisAvailable")
class StreamConsumerWorkerTest {

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", TestRedisConfig::redisHost);
        registry.add("spring.data.redis.port", TestRedisConfig::redisPort);
    }

    @Autowired private LoginEventService loginEventService;
    @Autowired private StreamConsumerWorker worker;
    @Autowired private RiskService riskService;
    @Autowired private StringRedisTemplate redisTemplate;

    @Test
    void processesOnlyNewEventsAndDoesNotReawardRisk() {
        String username = "test-" + UUID.randomUUID();
        String streamKey = "login:stream:" + username;
        String cursorKey = "worker:lastid:" + username;
        try {
            for (int device = 1; device <= 4; device++) {
                loginEventService.recordAttempt(new LoginRequest(
                        username, "synthetic-worker-test", "192.0.2." + device,
                        "worker-test-device-" + device), false);
            }

            worker.pollStreams();
            assertThat(riskService.getRiskScore(username)).isEqualTo(70.0);
            assertThat(redisTemplate.opsForValue().get(cursorKey)).isNotNull();

            worker.pollStreams();
            assertThat(riskService.getRiskScore(username)).isEqualTo(70.0);
        } finally {
            redisTemplate.delete(streamKey);
            redisTemplate.delete("devices:hll:" + username);
            redisTemplate.delete(cursorKey);
            redisTemplate.opsForSet().remove("active:usernames", username);
            redisTemplate.opsForZSet().remove("risk:hotlist", username);
        }
    }
}
