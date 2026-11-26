package com.cloudlabcopilot.knowledge.domain.port;

import java.util.List;
import java.util.Optional;

import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;

/**
 * 知识卡片热点搜索缓存端口。
 *
 * <p>查询侧只感知"缓存命中/未命中"，写侧在卡片状态变化时整体失效搜索缓存。
 */
public interface KnowledgeSearchCachePort {

    Optional<List<KnowledgeCardSearchHit>> find(KnowledgeCardSearchQuery query);

    void put(KnowledgeCardSearchQuery query, List<KnowledgeCardSearchHit> hits);

    void evictAll();
}
