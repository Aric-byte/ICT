package com.cloudlabcopilot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Data;

/**
 * 华为云 DCS Redis 接入配置。
 *
 * <p>当 {@code cloudlab.redis.enabled=false} 时，所有 Redis 相关能力必须自动切换为进程内限流与直查数据库，
 * 不得强依赖外部 Redis。
 */
@Data
@Component
@ConfigurationProperties(prefix = "cloudlab.redis")
public class RedisIntegrationProperties {

    /** 是否启用 Redis（连接华为云 DCS Redis 7）。 */
    private boolean enabled = false;

    /** 单个限流窗口内允许的最大诊断请求数。 */
    private int rateLimitPerWindow = 60;

    /** 限流窗口长度（秒）。 */
    private int rateLimitWindowSeconds = 60;

    /** 知识卡片热点搜索结果缓存时长（秒），默认 5 分钟。 */
    private int knowledgeCacheTtlSeconds = 300;

    /** 进程内降级窗口的最大操作者条目数，超出后按最旧窗口淘汰。 */
    private int localWindowMaxEntries = 10000;
}
