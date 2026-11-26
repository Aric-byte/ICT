package com.cloudlabcopilot.knowledge.infrastructure.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardCauseView;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeSearchCachePort;
import com.cloudlabcopilot.knowledge.infrastructure.converter.KnowledgeCardConverter;
import com.cloudlabcopilot.knowledge.infrastructure.entity.KnowledgeCardCauseEntity;
import com.cloudlabcopilot.knowledge.infrastructure.entity.KnowledgeCardEntity;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardCauseMapper;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardMapper;

class KnowledgeCardQueryAdapterTest {

    private KnowledgeCardMapper cardMapper;
    private KnowledgeCardCauseMapper causeMapper;
    private KnowledgeSearchCachePort searchCache;
    private KnowledgeCardQueryAdapter adapter;

    @BeforeEach
    void setUp() {
        cardMapper = mock(KnowledgeCardMapper.class);
        causeMapper = mock(KnowledgeCardCauseMapper.class);
        searchCache = mock(KnowledgeSearchCachePort.class);
        when(searchCache.find(any())).thenReturn(Optional.empty());
        adapter =
                new KnowledgeCardQueryAdapter(cardMapper, causeMapper, mock(KnowledgeCardConverter.class), searchCache);
    }

    @Test
    @DisplayName("Redis 正常命中时直接返回缓存且不查数据库")
    void cacheHitSkipsDatabase() {
        KnowledgeCardSearchHit cachedHit = new KnowledgeCardSearchHit(9L, "JAVA", "缓存命中", "症状", "下一步", "验证", List.of());
        when(searchCache.find(any())).thenReturn(Optional.of(List.of(cachedHit)));

        List<KnowledgeCardSearchHit> hits = adapter.search(new KnowledgeCardSearchQuery("JAVA", "cached", 6));

        assertThat(hits).containsExactly(cachedHit);
        verify(cardMapper, never()).search(any(), any(), any());
    }

    @Test
    @DisplayName("缓存未命中时回源数据库并回填缓存")
    void cacheMissQueriesDatabaseAndPuts() {
        when(cardMapper.search(any(), any(), any())).thenReturn(List.of(card(5L, "JAVA", "甲", "症状", "下一步", "验证")));
        when(causeMapper.selectList(any())).thenReturn(List.of());

        adapter.search(new KnowledgeCardSearchQuery("JAVA", "miss", 6));

        verify(cardMapper).search(eq("JAVA"), eq("miss"), eq("%miss%"));
        verify(searchCache).put(any(), any());
    }

    @Test
    @DisplayName("检索命中时映射全部字段与成因视图")
    void mapsAllFields() {
        when(cardMapper.search(any(), any(), any())).thenReturn(List.of(card(101L, "JAVA", "空指针", "症状", "下一步", "验证")));
        when(causeMapper.selectList(any())).thenReturn(List.of(cause(101L, "变量未初始化", "HIGH", 1)));

        List<KnowledgeCardSearchHit> hits = adapter.search(new KnowledgeCardSearchQuery("JAVA", "NullPointer", 6));

        assertThat(hits).hasSize(1);
        KnowledgeCardSearchHit hit = hits.get(0);
        assertThat(hit.id()).isEqualTo(101L);
        assertThat(hit.techStack()).isEqualTo("JAVA");
        assertThat(hit.title()).isEqualTo("空指针");
        assertThat(hit.symptom()).isEqualTo("症状");
        assertThat(hit.safeNextStep()).isEqualTo("下一步");
        assertThat(hit.verificationMethod()).isEqualTo("验证");
        assertThat(hit.causes()).containsExactly(new KnowledgeCardCauseView("变量未初始化", "HIGH", 1));
    }

    @Test
    @DisplayName("成因按 cardId 分组并按 sortNo 升序，空 sortNo 兜底为 1")
    void groupsCausesByCardIdAndSorts() {
        when(cardMapper.search(any(), any(), any()))
                .thenReturn(List.of(
                        card(1L, "JAVA", "甲", "症状甲", "下一步甲", "验证甲"), card(2L, "JAVA", "乙", "症状乙", "下一步乙", "验证乙")));
        when(causeMapper.selectList(any()))
                .thenReturn(List.of(
                        cause(1L, "原因二", "HIGH", 2), cause(1L, "原因一", "LOW", 1), cause(2L, "原因丁", "MEDIUM", null)));

        List<KnowledgeCardSearchHit> hits = adapter.search(new KnowledgeCardSearchQuery("JAVA", "异常", 6));

        assertThat(hits).hasSize(2);
        assertThat(hits.get(0).causes())
                .containsExactly(
                        new KnowledgeCardCauseView("原因一", "LOW", 1), new KnowledgeCardCauseView("原因二", "HIGH", 2));
        assertThat(hits.get(1).causes()).containsExactly(new KnowledgeCardCauseView("原因丁", "MEDIUM", 1));
    }

    @Test
    @DisplayName("检索无命中返回空列表且不触发成因查询")
    void emptyResultSkipsCauseQuery() {
        when(cardMapper.search(any(), any(), any())).thenReturn(List.of());

        assertThat(adapter.search(new KnowledgeCardSearchQuery("JAVA", "不存在", 6)))
                .isEmpty();
        verify(causeMapper, never()).selectList(any());
    }

    @Test
    @DisplayName("limit 仅作结果上限，不改变 SQL 侧上限语义")
    void limitOnlyBoundsResult() {
        when(cardMapper.search(any(), any(), any()))
                .thenReturn(List.of(
                        card(1L, "JAVA", "甲", "症状甲", "下一步甲", "验证甲"), card(2L, "JAVA", "乙", "症状乙", "下一步乙", "验证乙")));
        when(causeMapper.selectList(any())).thenReturn(List.of());

        assertThat(adapter.search(new KnowledgeCardSearchQuery("JAVA", "kw", 1)))
                .hasSize(1);
        assertThat(adapter.search(new KnowledgeCardSearchQuery("JAVA", "kw", 100)))
                .hasSize(2);
        verify(cardMapper, times(2)).search(eq("JAVA"), eq("kw"), eq("%kw%"));
    }

    private KnowledgeCardEntity card(
            Long id, String techStack, String title, String symptom, String safeNextStep, String verificationMethod) {
        KnowledgeCardEntity entity = new KnowledgeCardEntity();
        entity.setId(id);
        entity.setTechStack(techStack);
        entity.setTitle(title);
        entity.setSymptom(symptom);
        entity.setSafeNextStep(safeNextStep);
        entity.setVerificationMethod(verificationMethod);
        return entity;
    }

    private KnowledgeCardCauseEntity cause(Long cardId, String causeText, String confidence, Integer sortNo) {
        KnowledgeCardCauseEntity entity = new KnowledgeCardCauseEntity();
        entity.setCardId(cardId);
        entity.setCauseText(causeText);
        entity.setConfidence(confidence);
        entity.setSortNo(sortNo);
        return entity;
    }
}
