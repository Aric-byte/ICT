package com.cloudlabcopilot.diagnosis.infrastructure.adapter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.cloudlabcopilot.config.RedisIntegrationProperties;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisRateLimitPort;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * 基于华为云 DCS Redis 的诊断限流器，固定窗口计数并设置 TTL。
 *
 * <p>Redis 关闭、连接超时或命令异常时自动回落到进程内固定窗口计数，保证接口不因缓存故障返回 500。
 */
@Component
public class RedisDiagnosisRateLimitAdapter implements DiagnosisRateLimitPort {

    private static final Logger log = LoggerFactory.getLogger(RedisDiagnosisRateLimitAdapter.class);

    private static final String KEY_PREFIX = "cloudlab:diagnosis:ratelimit:";
    private static final String METRIC_NAME = "cloudlab.redis.ratelimit";
    private static final String MODULE = "diagnosis";
    private static final int MAX_OPERATOR_ID_LENGTH = 128;
    private static final int LOCAL_PURGE_INTERVAL = 256;

    private final StringRedisTemplate redisTemplate;
    private final RedisIntegrationProperties properties;
    private final MeterRegistry meterRegistry;
    private final ConcurrentHashMap<String, LocalWindow> localWindows = new ConcurrentHashMap<>();
    private final AtomicLong localOperations = new AtomicLong();

    public RedisDiagnosisRateLimitAdapter(
            StringRedisTemplate redisTemplate, RedisIntegrationProperties properties, MeterRegistry meterRegistry) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.meterRegistry = meterRegistry;
    }

    @Override
    public RateLimitResult tryAcquire(String operatorId) {
        String safeOperator = safeOperatorId(operatorId);
        if (properties.isEnabled()) {
            try {
                RateLimitResult result = acquireFromRedis(safeOperator);
                record(result.allowed() ? "allowed" : "rejected");
                return result;
            } catch (RuntimeException e) {
                record("degraded");
                log.warn("Redis 限流不可用，自动降级为进程内限流: cause={}", e.getClass().getSimpleName());
            }
        }
        RateLimitResult result = acquireLocally(safeOperator);
        record(result.allowed() ? "allowed" : "rejected");
        return result;
    }

    private String safeOperatorId(String operatorId) {
        String safe = operatorId == null || operatorId.isBlank() ? "anonymous" : operatorId.trim();
        if (safe.length() > MAX_OPERATOR_ID_LENGTH) {
            log.warn("诊断限流操作者标识超长，已截断至 {} 字符: actualLength={}", MAX_OPERATOR_ID_LENGTH, safe.length());
            return safe.substring(0, MAX_OPERATOR_ID_LENGTH);
        }
        return safe;
    }

    private RateLimitResult acquireFromRedis(String operatorId) {
        String key = KEY_PREFIX + operatorId;
        int limit = limit();
        Duration window = window();
        Long count = redisTemplate.opsForValue().increment(key);
        long current = count == null ? 0L : count;
        if (current == 1L) {
            redisTemplate.expire(key, window);
        }
        if (current <= limit) {
            return new RateLimitResult(true, Math.max(0, limit - current), 0L);
        }
        return new RateLimitResult(false, 0L, remainingSeconds(key, window));
    }

    private long remainingSeconds(String key, Duration window) {
        Long ttl = redisTemplate.getExpire(key, TimeUnit.SECONDS);
        return ttl == null || ttl <= 0 ? window.getSeconds() : ttl;
    }

    private RateLimitResult acquireLocally(String operatorId) {
        int limit = limit();
        long windowMillis = windowMillis();
        long now = System.currentTimeMillis();
        evictExpiredLocalWindowsIfNeeded(now, windowMillis);
        LocalWindow window = localWindows.compute(operatorId, (key, existing) -> {
            if (existing == null || now - existing.startMillis >= windowMillis) {
                return new LocalWindow(now, 1L);
            }
            existing.count++;
            return existing;
        });
        trimLocalWindows(operatorId);
        if (window.count <= limit) {
            return new RateLimitResult(true, Math.max(0, limit - window.count), 0L);
        }
        long elapsed = now - window.startMillis;
        long retryAfter = Math.max(1L, (windowMillis - elapsed + 999L) / 1000L);
        return new RateLimitResult(false, 0L, retryAfter);
    }

    private void evictExpiredLocalWindowsIfNeeded(long now, long windowMillis) {
        long operations = localOperations.incrementAndGet();
        if (operations % LOCAL_PURGE_INTERVAL != 0) {
            return;
        }
        localWindows.entrySet().removeIf(entry -> now - entry.getValue().startMillis >= windowMillis);
    }

    private void trimLocalWindows(String currentOperatorId) {
        int maxEntries = Math.max(1, properties.getLocalWindowMaxEntries());
        if (localWindows.size() <= maxEntries) {
            return;
        }
        List<Map.Entry<String, LocalWindow>> snapshot = new ArrayList<>(localWindows.entrySet());
        snapshot.sort(Comparator.comparingLong((Map.Entry<String, LocalWindow> entry) -> entry.getValue().startMillis));
        int overflow = localWindows.size() - maxEntries;
        for (Map.Entry<String, LocalWindow> entry : snapshot) {
            if (overflow <= 0) {
                break;
            }
            if (entry.getKey().equals(currentOperatorId)) {
                continue;
            }
            if (localWindows.remove(entry.getKey(), entry.getValue())) {
                overflow--;
            }
        }
    }

    private int limit() {
        return Math.max(1, properties.getRateLimitPerWindow());
    }

    private Duration window() {
        return Duration.ofSeconds(Math.max(1, properties.getRateLimitWindowSeconds()));
    }

    private long windowMillis() {
        return Math.max(1, properties.getRateLimitWindowSeconds()) * 1000L;
    }

    private void record(String outcome) {
        meterRegistry.counter(METRIC_NAME, "module", MODULE, "outcome", outcome).increment();
    }

    int localWindowCount() {
        return localWindows.size();
    }

    private static final class LocalWindow {

        private final long startMillis;
        private long count;

        private LocalWindow(long startMillis, long count) {
            this.startMillis = startMillis;
            this.count = count;
        }
    }
}
