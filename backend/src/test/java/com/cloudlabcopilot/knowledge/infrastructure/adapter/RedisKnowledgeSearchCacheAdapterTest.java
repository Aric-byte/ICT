package com.cloudlabcopilot.knowledge.infrastructure.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.cloudlabcopilot.config.RedisIntegrationProperties;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardCauseView;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

@DisplayName("Redis 知识卡片热点缓存")
class RedisKnowledgeSearchCacheAdapterTest {

    private static final KnowledgeCardSearchQuery QUERY = new KnowledgeCardSearchQuery("JAVA", "NullPointer", 6);

    private static final List<KnowledgeCardSearchHit> HITS = List.of(new KnowledgeCardSearchHit(
            1L, "JAVA", "空指针", "症状", "下一步", "验证", List.of(new KnowledgeCardCauseView("变量未初始化", "HIGH", 1))));

    private StringRedisTemplate redisTemplate;
    private ValueOperations<String, String> valueOperations;
    private RedisIntegrationProperties properties;
    private SimpleMeterRegistry meterRegistry;
    private RedisKnowledgeSearchCacheAdapter adapter;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        redisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        properties = new RedisIntegrationProperties();
        properties.setEnabled(true);
        meterRegistry = new SimpleMeterRegistry();
        adapter = new RedisKnowledgeSearchCacheAdapter(redisTemplate, properties, objectMapper, meterRegistry);
    }

    @Test
    @DisplayName("Redis 正常命中：反序列化缓存值并保持字段完整")
    void readsCachedHits() throws Exception {
        when(valueOperations.get(RedisKnowledgeSearchCacheAdapter.cacheKey(QUERY)))
                .thenReturn(objectMapper.writeValueAsString(HITS));

        Optional<List<KnowledgeCardSearchHit>> cached = adapter.find(QUERY);

        assertThat(cached).isPresent();
        assertThat(cached.get()).hasSize(1);
        assertThat(cached.get().get(0).title()).isEqualTo("空指针");
        assertThat(cached.get().get(0).causes()).containsExactly(new KnowledgeCardCauseView("变量未初始化", "HIGH", 1));
    }

    @Test
    @DisplayName("缓存写入使用 5 分钟 TTL")
    void writesWithFiveMinuteTtl() throws Exception {
        adapter.put(QUERY, HITS);

        verify(valueOperations)
                .set(
                        eq(RedisKnowledgeSearchCacheAdapter.cacheKey(QUERY)),
                        eq(objectMapper.writeValueAsString(HITS)),
                        eq(Duration.ofSeconds(300)));
    }

    @Test
    @DisplayName("Redis 异常时读取返回空、写入与失效静默跳过，不抛出异常")
    void degradesOnRedisFailure() {
        when(valueOperations.get(anyString())).thenThrow(new RedisConnectionFailureException("redis down"));
        doThrow(new RedisConnectionFailureException("redis down"))
                .when(valueOperations)
                .set(anyString(), anyString(), any(Duration.class));
        when(redisTemplate.scan(any(ScanOptions.class))).thenThrow(new RedisConnectionFailureException("redis down"));

        assertThat(adapter.find(QUERY)).isEmpty();
        assertThatCode(() -> adapter.put(QUERY, HITS)).doesNotThrowAnyException();
        assertThatCode(adapter::evictAll).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("卡片状态更新时通过 SCAN 分批删除全部搜索缓存")
    void evictsByScan() {
        Cursor<String> cursor = mock(Cursor.class);
        when(cursor.hasNext()).thenReturn(true, true, false);
        when(cursor.next()).thenReturn("cloudlab:knowledge:search:a", "cloudlab:knowledge:search:b");
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);

        adapter.evictAll();

        verify(redisTemplate).delete(List.of("cloudlab:knowledge:search:a", "cloudlab:knowledge:search:b"));
        verify(redisTemplate, never()).keys(anyString());
    }

    @Test
    @DisplayName("总开关关闭时不访问 Redis")
    void disabledSkipsRedis() {
        properties.setEnabled(false);

        assertThat(adapter.find(QUERY)).isEmpty();
        assertThatCode(() -> adapter.put(QUERY, HITS)).doesNotThrowAnyException();
        assertThatCode(adapter::evictAll).doesNotThrowAnyException();
        verify(valueOperations, never()).get(anyString());
        verify(redisTemplate, never()).scan(any(ScanOptions.class));
    }

    @Test
    @DisplayName("techStack 或 keyword 为空时不发起 Redis 调用")
    void skipsUncacheableQueries() {
        assertThat(adapter.find(new KnowledgeCardSearchQuery(null, "NullPointer", 6)))
                .isEmpty();
        assertThat(adapter.find(new KnowledgeCardSearchQuery("JAVA", " ", 6))).isEmpty();
        assertThatCode(() -> adapter.put(new KnowledgeCardSearchQuery(null, "NullPointer", 6), HITS))
                .doesNotThrowAnyException();
        verify(valueOperations, never()).get(anyString());
        verify(valueOperations, never()).set(anyString(), anyString(), any(Duration.class));
    }

    @Test
    @DisplayName("缓存值包含未知字段或缺省字段时仍可反序列化")
    void toleratesUnknownAndMissingFields() {
        String withUnknownField = "[{\"id\":1,\"techStack\":\"JAVA\",\"title\":\"未知字段\",\"symptom\":\"症状\","
                + "\"safeNextStep\":\"下一步\",\"verificationMethod\":\"验证\",\"causes\":[],\"legacyField\":\"ignored\"}]";
        String missingVerification = "[{\"id\":2,\"techStack\":\"JAVA\",\"title\":\"缺省字段\",\"symptom\":\"症状\","
                + "\"safeNextStep\":\"下一步\",\"causes\":[]}]";

        when(valueOperations.get(RedisKnowledgeSearchCacheAdapter.cacheKey(QUERY)))
                .thenReturn(withUnknownField, missingVerification);

        assertThat(adapter.find(QUERY).orElseThrow())
                .extracting(KnowledgeCardSearchHit::title)
                .containsExactly("未知字段");
        assertThat(adapter.find(QUERY).orElseThrow())
                .extracting(KnowledgeCardSearchHit::title)
                .containsExactly("缺省字段");
    }

    @Test
    @DisplayName("缓存命中、未命中与失效写入指标")
    void recordsCacheMetrics() throws Exception {
        when(valueOperations.get(RedisKnowledgeSearchCacheAdapter.cacheKey(QUERY)))
                .thenReturn(objectMapper.writeValueAsString(HITS), (String) null);
        adapter.find(QUERY);
        adapter.find(QUERY);

        Cursor<String> cursor = mock(Cursor.class);
        when(cursor.hasNext()).thenReturn(true, false);
        when(cursor.next()).thenReturn("cloudlab:knowledge:search:x");
        when(redisTemplate.scan(any(ScanOptions.class))).thenReturn(cursor);
        adapter.evictAll();

        assertThat(metricCount("hit")).isEqualTo(1.0);
        assertThat(metricCount("miss")).isEqualTo(1.0);
        assertThat(metricCount("evicted")).isEqualTo(1.0);
    }

    @Test
    @DisplayName("降级日志不包含连接串或密码字面量")
    void logsWithoutSensitiveMessage() {
        Logger logger = (Logger) LoggerFactory.getLogger(RedisKnowledgeSearchCacheAdapter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            when(valueOperations.get(anyString()))
                    .thenThrow(new RedisConnectionFailureException("redis://user:password=secret123@host"));
            adapter.find(QUERY);

            assertThat(appender.list)
                    .extracting(ILoggingEvent::getFormattedMessage)
                    .allSatisfy(message -> assertThat(message).doesNotContain("secret123"));
        } finally {
            logger.detachAppender(appender);
        }
    }

    private double metricCount(String outcome) {
        return meterRegistry
                .get("cloudlab.redis.cache")
                .tag("outcome", outcome)
                .counter()
                .count();
    }
}
