package com.cacheguard;

import static org.assertj.core.api.Assertions.assertThat;

import com.cacheguard.model.RiskClassification;
import com.cacheguard.service.RiskService;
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
class RiskServiceTest {

    @DynamicPropertySource
    static void redisProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.data.redis.host", TestRedisConfig::redisHost);
        registry.add("spring.data.redis.port", TestRedisConfig::redisPort);
    }

    @Autowired private RiskService riskService;
    @Autowired private StringRedisTemplate redisTemplate;

    @Test
    void scoresEachStreamEntryOnceAndDoesNotMoveCursorBackwards() {
        String username = "test-" + UUID.randomUUID();
        String cursorKey = "worker:lastid:" + username;
        try {
            assertThat(riskService.scoreEventOnce(username, cursorKey, "100-0", 10.0)).isEqualTo(10.0);
            assertThat(riskService.scoreEventOnce(username, cursorKey, "100-0", 10.0)).isEqualTo(10.0);
            assertThat(riskService.scoreEventOnce(username, cursorKey, "101-0", 5.0)).isEqualTo(15.0);
            assertThat(riskService.scoreEventOnce(username, cursorKey, "100-1", 50.0)).isEqualTo(15.0);
            assertThat(redisTemplate.opsForValue().get(cursorKey)).isEqualTo("101-0");
        } finally {
            redisTemplate.delete(cursorKey);
            redisTemplate.opsForZSet().remove("risk:hotlist", username);
        }
    }

    @Test
    void classifiesRiskUsingTheConfiguredLoginGateBoundaries() {
        assertThat(riskService.classifyRisk(29.99)).isEqualTo(RiskClassification.LOW);
        assertThat(riskService.classifyRisk(30.0)).isEqualTo(RiskClassification.MEDIUM);
        assertThat(riskService.classifyRisk(59.99)).isEqualTo(RiskClassification.MEDIUM);
        assertThat(riskService.classifyRisk(60.0)).isEqualTo(RiskClassification.HIGH);
    }
}
