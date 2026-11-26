package com.cloudlabcopilot.diagnosis.infrastructure.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.cloudlabcopilot.config.RedisIntegrationProperties;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisRateLimitPort.RateLimitResult;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

@DisplayName("Redis 诊断限流器")
class RedisDiagnosisRateLimitAdapterTest {

    private static final String KEY = "cloudlab:diagnosis:ratelimit:student-1";

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;
    private RedisIntegrationProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private RedisDiagnosisRateLimitAdapter adapter;

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        properties = new RedisIntegrationProperties();
        properties.setEnabled(true);
        properties.setRateLimitPerWindow(2);
        properties.setRateLimitWindowSeconds(60);
        meterRegistry = new SimpleMeterRegistry();
        adapter = new RedisDiagnosisRateLimitAdapter(redisTemplate, properties, meterRegistry);
    }

    @Test
    @DisplayName("Redis 正常命中：窗口内前两次放行，第三次拒绝并返回 TTL")
    void countsWithinWindow() {
        when(valueOperations.increment(KEY)).thenReturn(1L, 2L, 3L);
        when(redisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);
        when(redisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenReturn(23L);

        assertThat(adapter.tryAcquire("student-1").allowed()).isTrue();
        assertThat(adapter.tryAcquire("student-1").allowed()).isTrue();
        RateLimitResult denied = adapter.tryAcquire("student-1");
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.retryAfterSeconds()).isEqualTo(23L);
    }

    @Test
    @DisplayName("Redis 异常时自动降级为进程内限流且不抛出异常")
    void fallsBackToLocalOnRedisFailure() {
        when(valueOperations.increment(anyString())).thenThrow(new RedisConnectionFailureException("redis down"));

        assertThat(adapter.tryAcquire("student-2").allowed()).isTrue();
        assertThat(adapter.tryAcquire("student-2").allowed()).isTrue();
        RateLimitResult denied = adapter.tryAcquire("student-2");
        assertThat(denied.allowed()).isFalse();
        assertThat(denied.retryAfterSeconds()).isPositive();
        assertThat(metricCount("degraded")).isEqualTo(3.0);
    }

    @Test
    @DisplayName("operatorId 空值与空白统一归并为 anonymous，并去除首尾空白")
    void normalizesOperatorId() {
        when(valueOperations.increment("cloudlab:diagnosis:ratelimit:anonymous"))
                .thenReturn(1L);
        when(valueOperations.increment("cloudlab:diagnosis:ratelimit:student-3"))
                .thenReturn(1L);
        when(redisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);

        assertThat(adapter.tryAcquire(null).allowed()).isTrue();
        assertThat(adapter.tryAcquire("   ").allowed()).isTrue();
        assertThat(adapter.tryAcquire("  student-3  ").allowed()).isTrue();

        verify(valueOperations, times(2)).increment("cloudlab:diagnosis:ratelimit:anonymous");
        verify(valueOperations).increment("cloudlab:diagnosis:ratelimit:student-3");
    }

    @Test
    @DisplayName("operatorId 超过 128 字符时截断后写入 Redis")
    void truncatesLongOperatorId() {
        String expectedKey = "cloudlab:diagnosis:ratelimit:" + "x".repeat(128);
        when(valueOperations.increment(expectedKey)).thenReturn(1L);
        when(redisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);

        assertThat(adapter.tryAcquire("x".repeat(200)).allowed()).isTrue();

        verify(valueOperations).increment(expectedKey);
    }

    @Test
    @DisplayName("本地降级窗口达到容量上限后按最旧窗口淘汰")
    void boundsLocalWindows() {
        properties.setEnabled(false);
        properties.setLocalWindowMaxEntries(2);

        adapter.tryAcquire("a");
        adapter.tryAcquire("b");
        adapter.tryAcquire("c");

        assertThat(adapter.localWindowCount()).isLessThanOrEqualTo(2);
    }

    @Test
    @DisplayName("限流结果写入 allowed / rejected 指标")
    void recordsDecisionMetrics() {
        when(valueOperations.increment(KEY)).thenReturn(1L, 2L, 3L);
        when(redisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);
        when(redisTemplate.getExpire(anyString(), any(TimeUnit.class))).thenReturn(10L);

        adapter.tryAcquire("student-1");
        adapter.tryAcquire("student-1");
        adapter.tryAcquire("student-1");

        assertThat(metricCount("allowed")).isEqualTo(2.0);
        assertThat(metricCount("rejected")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("降级日志不包含连接串或密码字面量")
    void logsWithoutSensitiveMessage() {
        Logger logger = (Logger) LoggerFactory.getLogger(RedisDiagnosisRateLimitAdapter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            when(valueOperations.increment(anyString()))
                    .thenThrow(new RedisConnectionFailureException("redis://user:password=secret123@host"));
            adapter.tryAcquire("student-4");

            assertThat(appender.list)
                    .extracting(ILoggingEvent::getFormattedMessage)
                    .allSatisfy(message -> assertThat(message).doesNotContain("secret123"));
        } finally {
            logger.detachAppender(appender);
        }
    }

    private double metricCount(String outcome) {
        return meterRegistry
                .get("cloudlab.redis.ratelimit")
                .tag("outcome", outcome)
                .counter()
                .count();
    }
}
