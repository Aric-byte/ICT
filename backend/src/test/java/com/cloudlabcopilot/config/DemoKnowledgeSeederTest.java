package com.cloudlabcopilot.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.cloudlabcopilot.knowledge.application.KnowledgeCardService;
import com.cloudlabcopilot.knowledge.domain.model.KnowledgeCard;

@DisplayName("知识种子异常分级")
class DemoKnowledgeSeederTest {

    private KnowledgeCardService service;
    private DemoKnowledgeSeeder seeder;

    @BeforeEach
    void setUp() {
        service = mock(KnowledgeCardService.class);
        seeder = new DemoKnowledgeSeeder(service);
    }

    private DemoKnowledgeSeeder.Template template() {
        return new DemoKnowledgeSeeder.Template("NPE", "症状", "下一步", "验证", "NullPointerException", "原因");
    }

    private List<DemoKnowledgeSeeder.Template> templates() {
        return List.of(template());
    }

    @Test
    @DisplayName("正常写入并发布计为成功")
    void countsInserted() {
        when(service.createCard(any()))
                .thenReturn(KnowledgeCard.builder().id(1L).build());

        int[] stats = seeder.seed("JAVA", "Java Core", templates());

        assertThat(stats[0]).isEqualTo(1);
        assertThat(stats[1]).isZero();
        assertThat(stats[2]).isZero();
        verify(service).updateStatus(1L, "PUBLISHED", "APPROVED");
    }

    @Test
    @DisplayName("唯一来源冲突计为已存在而非失败")
    void treatsUniqueSourceConflictAsSkipped() {
        when(service.createCard(any()))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate key value violates unique constraint \"uk_knowledge_card_source\""));

        int[] stats = seeder.seed("JAVA", "Java Core", templates());

        assertThat(stats[0]).isZero();
        assertThat(stats[1]).isEqualTo(1);
        assertThat(stats[2]).isZero();
    }

    @Test
    @DisplayName("CHECK 约束失败计为失败并暴露约束名")
    void countsCheckConstraintFailureAsFailed() {
        when(service.createCard(any()))
                .thenThrow(new DataIntegrityViolationException(
                        "new row violates check constraint \"ck_knowledge_tech_stack\""));

        int[] stats = seeder.seed("JAVA", "Java Core", templates());

        assertThat(stats[2]).isEqualTo(1);
        assertThat(stats[1]).isZero();
    }

    @Test
    @DisplayName("发布失败计为失败且不增加成功数")
    void countsPublishFailureAsFailed() {
        when(service.createCard(any()))
                .thenReturn(KnowledgeCard.builder().id(7L).build());
        doThrow(new IllegalStateException("publish boom")).when(service).updateStatus(7L, "PUBLISHED", "APPROVED");

        int[] stats = seeder.seed("JAVA", "Java Core", templates());

        assertThat(stats[0]).isZero();
        assertThat(stats[2]).isEqualTo(1);
    }
}
