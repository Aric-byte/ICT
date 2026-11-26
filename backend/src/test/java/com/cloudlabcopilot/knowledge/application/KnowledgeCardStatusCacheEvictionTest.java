package com.cloudlabcopilot.knowledge.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.knowledge.domain.guard.KnowledgeCardGuard;
import com.cloudlabcopilot.knowledge.domain.model.KnowledgeCard;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeSearchCachePort;
import com.cloudlabcopilot.knowledge.infrastructure.converter.KnowledgeCardConverter;
import com.cloudlabcopilot.knowledge.infrastructure.entity.KnowledgeCardEntity;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardCauseMapper;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardErrorPatternMapper;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardMapper;

@DisplayName("知识卡片状态更新触发缓存失效")
class KnowledgeCardStatusCacheEvictionTest {

    @Test
    @DisplayName("状态流转成功后调用 evictAll 清理热点搜索缓存")
    void evictsSearchCacheAfterStatusUpdate() {
        KnowledgeCardMapper cardMapper = mock(KnowledgeCardMapper.class);
        KnowledgeCardErrorPatternMapper patternMapper = mock(KnowledgeCardErrorPatternMapper.class);
        KnowledgeCardCauseMapper causeMapper = mock(KnowledgeCardCauseMapper.class);
        KnowledgeCardConverter converter = mock(KnowledgeCardConverter.class);
        KnowledgeSearchCachePort searchCache = mock(KnowledgeSearchCachePort.class);

        KnowledgeCardEntity entity = new KnowledgeCardEntity();
        entity.setId(1L);
        entity.setStatus("DRAFT");
        entity.setReviewStatus("PENDING");
        when(cardMapper.selectById(1L)).thenReturn(entity);
        when(patternMapper.selectList(any())).thenReturn(List.of());
        when(causeMapper.selectList(any())).thenReturn(List.of());
        when(converter.toDomain(any(), any(), any()))
                .thenReturn(KnowledgeCard.builder().id(1L).build());

        KnowledgeCardService service = new KnowledgeCardService(
                cardMapper, patternMapper, causeMapper, converter, mock(KnowledgeCardGuard.class), searchCache);

        KnowledgeCard card = service.updateStatus(1L, "PUBLISHED", "APPROVED");

        assertThat(card.getId()).isEqualTo(1L);
        verify(cardMapper).updateById(entity);
        verify(searchCache).evictAll();
    }

    @Test
    @DisplayName("校验失败（PUBLISHED 非 APPROVED）时不失效缓存")
    void doesNotEvictWhenValidationFails() {
        KnowledgeCardMapper cardMapper = mock(KnowledgeCardMapper.class);
        KnowledgeSearchCachePort searchCache = mock(KnowledgeSearchCachePort.class);
        KnowledgeCardEntity entity = new KnowledgeCardEntity();
        entity.setId(2L);
        when(cardMapper.selectById(2L)).thenReturn(entity);

        KnowledgeCardService service = new KnowledgeCardService(
                cardMapper,
                mock(KnowledgeCardErrorPatternMapper.class),
                mock(KnowledgeCardCauseMapper.class),
                mock(KnowledgeCardConverter.class),
                mock(KnowledgeCardGuard.class),
                searchCache);

        assertThatThrownBy(() -> service.updateStatus(2L, "PUBLISHED", "PENDING"))
                .isInstanceOf(BusinessException.class)
                .satisfies(exception -> assertThat(((BusinessException) exception).getErrorCode())
                        .isEqualTo(ErrorCode.INVALID_PARAMETER));

        verify(cardMapper, never()).updateById(any());
        verify(searchCache, never()).evictAll();
    }
}
