package com.cloudlabcopilot.knowledge.infrastructure.adapter;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;

import com.cloudlabcopilot.config.RedisIntegrationProperties;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeSearchCachePort;

import io.micrometer.core.instrument.MeterRegistry;

/**
 * 基于华为云 DCS Redis 的知识卡片热点查询缓存。
 *
 * <p>Key 统一为 {@code cloudlab:knowledge:search:{sha256}}，默认 TTL 5 分钟；Redis 关闭或异常时读取返回空、
 * 写入与失效静默跳过，由调用方回源数据库。
 */
@Component
public class RedisKnowledgeSearchCacheAdapter implements KnowledgeSearchCachePort {

    private static final Logger log = LoggerFactory.getLogger(RedisKnowledgeSearchCacheAdapter.class);

    static final String KEY_PREFIX = "cloudlab:knowledge:search:";
    private static final String METRIC_NAME = "cloudlab.redis.cache";
    private static final String MODULE = "knowledge";
    private static final int SCAN_BATCH_SIZE = 500;
    private static final int MAX_SCAN_ITERATIONS = 200;

    private static final TypeReference<List<KnowledgeCardSearchHit>> HIT_LIST = new TypeReference<>() {};

    private final StringRedisTemplate redisTemplate;
    private final RedisIntegrationProperties properties;
    private final ObjectMapper objectMapper;
    private final MeterRegistry meterRegistry;

    public RedisKnowledgeSearchCacheAdapter(
            StringRedisTemplate redisTemplate,
            RedisIntegrationProperties properties,
            ObjectMapper objectMapper,
            MeterRegistry meterRegistry) {
        this.redisTemplate = redisTemplate;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.meterRegistry = meterRegistry;
    }

    @Override
    public Optional<List<KnowledgeCardSearchHit>> find(KnowledgeCardSearchQuery query) {
        if (!properties.isEnabled() || !cacheable(query)) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(cacheKey(query));
            if (json == null || json.isBlank()) {
                record("miss");
                return Optional.empty();
            }
            ObjectReader reader =
                    objectMapper.readerFor(HIT_LIST).without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
            record("hit");
            return Optional.of(reader.readValue(json));
        } catch (Exception e) {
            record("degraded");
            log.warn("知识卡片缓存读取失败，自动回源数据库: cause={}", e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    @Override
    public void put(KnowledgeCardSearchQuery query, List<KnowledgeCardSearchHit> hits) {
        if (!properties.isEnabled() || !cacheable(query) || hits == null) {
            return;
        }
        try {
            Duration ttl = Duration.ofSeconds(Math.max(1, properties.getKnowledgeCacheTtlSeconds()));
            redisTemplate.opsForValue().set(cacheKey(query), objectMapper.writeValueAsString(hits), ttl);
        } catch (Exception e) {
            record("degraded");
            log.warn("知识卡片缓存写入失败，本次直接返回数据库结果: cause={}", e.getClass().getSimpleName());
        }
    }

    @Override
    public void evictAll() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            List<String> batch = new ArrayList<>(SCAN_BATCH_SIZE);
            int iterations = 0;
            try (Cursor<String> cursor = redisTemplate.scan(ScanOptions.scanOptions()
                    .match(KEY_PREFIX + "*")
                    .count(SCAN_BATCH_SIZE)
                    .build())) {
                while (cursor.hasNext()) {
                    batch.add(cursor.next());
                    if (batch.size() >= SCAN_BATCH_SIZE) {
                        deleteBatch(batch);
                    }
                    if (++iterations >= MAX_SCAN_ITERATIONS) {
                        log.warn("知识卡片缓存失效达到扫描迭代上限，剩余 Key 等待 TTL 自然过期: maxIterations={}", MAX_SCAN_ITERATIONS);
                        break;
                    }
                }
            }
            if (!batch.isEmpty()) {
                deleteBatch(batch);
            }
        } catch (Exception e) {
            record("degraded");
            log.warn("知识卡片缓存失效失败，等待 TTL 自然过期: cause={}", e.getClass().getSimpleName());
        }
    }

    private void deleteBatch(List<String> batch) {
        List<String> toDelete = List.copyOf(batch);
        batch.clear();
        redisTemplate.delete(toDelete);
        record("evicted");
    }

    private static boolean cacheable(KnowledgeCardSearchQuery query) {
        return query != null
                && query.techStack() != null
                && !query.techStack().isBlank()
                && query.keyword() != null
                && !query.keyword().isBlank();
    }

    static String cacheKey(KnowledgeCardSearchQuery query) {
        String raw = query.techStack() + "|" + query.keyword() + "|" + query.limit();
        return KEY_PREFIX + sha256(raw);
    }

    private static String sha256(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private void record(String outcome) {
        meterRegistry.counter(METRIC_NAME, "module", MODULE, "outcome", outcome).increment();
    }
}
