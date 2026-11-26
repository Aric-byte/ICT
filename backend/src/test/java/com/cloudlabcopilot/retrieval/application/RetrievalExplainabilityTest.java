package com.cloudlabcopilot.retrieval.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;
import com.cloudlabcopilot.retrieval.domain.RetrievalIntentExtractor;
import com.cloudlabcopilot.retrieval.domain.model.RetrievalHit;

@DisplayName("检索可解释性")
class RetrievalExplainabilityTest {

    private KnowledgeCardQueryPort knowledgePort;
    private RetrievalIntentExtractor extractor;
    private RetrievalService service;

    @BeforeEach
    void setUp() {
        knowledgePort = mock(KnowledgeCardQueryPort.class);
        extractor = new RetrievalIntentExtractor();
        service = new RetrievalService(knowledgePort, extractor);
    }

    private KnowledgeCardSearchHit hit() {
        return new KnowledgeCardSearchHit(
                10L, "JAVA", "空指针", "运行时抛出 NullPointerException", "判空防守", "单元测试覆盖", List.of());
    }

    @Test
    @DisplayName("命中结果包含非空 reason 与 confidence")
    void hitContainsReasonAndConfidence() {
        when(knowledgePort.search(any())).thenReturn(List.of(hit()));

        List<RetrievalHit> hits = service.retrieve("relation t_user does not exist", "JAVA");

        assertThat(hits).hasSize(1);
        RetrievalHit result = hits.get(0);
        assertThat(result.reason()).contains("JAVA").contains("意图技术栈");
        assertThat(result.confidence()).isIn("HIGH", "MEDIUM", "LOW");
        assertThat(result.cardId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("无命中返回空列表且不抛错")
    void emptyResultReturnsEmptyList() {
        when(knowledgePort.search(any())).thenReturn(List.of());
        assertThat(service.retrieve("未知问题", "MYSQL")).isEmpty();
    }

    @Test
    @DisplayName("技术栈过滤与关键词传递生效")
    void techStackAndKeywordPropagated() {
        when(knowledgePort.search(any())).thenReturn(List.of(hit()));

        service.retrieve("NullPointerException", "OPENGAUSS");

        verify(knowledgePort)
                .search(argThat((KnowledgeCardSearchQuery query) ->
                        "OPENGAUSS".equals(query.techStack()) && query.keyword().contains("NullPointerException")));
    }

    @Test
    @DisplayName("检索异常降级为空列表")
    void searchFailureDegradesToEmpty() {
        when(knowledgePort.search(any())).thenThrow(new IllegalStateException("db down"));
        assertThat(service.retrieve("空指针", "JAVA")).isEmpty();
    }
}
