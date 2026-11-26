package com.cloudlabcopilot.diagnosis.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.NextStepView;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;
import com.cloudlabcopilot.diagnosis.infrastructure.entity.DiagnosisAnswerEntity;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisAnswerMapper;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisCitationMapper;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisQuestionMapper;

@DisplayName("诊断问答持久化裁剪与失败语义")
class DiagnosisPersistenceServiceTest {

    private DiagnosisQuestionMapper questionMapper;
    private DiagnosisAnswerMapper answerMapper;
    private DiagnosisCitationMapper citationMapper;
    private DiagnosisPersistenceService service;

    @BeforeEach
    void setUp() {
        questionMapper = mock(DiagnosisQuestionMapper.class);
        answerMapper = mock(DiagnosisAnswerMapper.class);
        citationMapper = mock(DiagnosisCitationMapper.class);
        service = new DiagnosisPersistenceService(
                questionMapper, answerMapper, citationMapper, new ObjectMapper(), new DiagnosisProperties());
    }

    @Test
    @DisplayName("超长 explanation 落库时裁剪到 200000 并写入标记")
    void truncatesExplanationBeforeInsert() {
        when(questionMapper.selectById("q-long")).thenReturn(null);
        AnswerView answer = answer("q-long", "x".repeat(AnswerTextGuard.MAX_EXPLANATION_LENGTH + 1));

        boolean persisted = service.persist(
                "q-long", new AskRequest("question", null, null, "JAVA", null), "op-1", answer, "NOT_STREAMED");

        assertThat(persisted).isTrue();
        ArgumentCaptor<DiagnosisAnswerEntity> captor = ArgumentCaptor.forClass(DiagnosisAnswerEntity.class);
        verify(answerMapper).insert(captor.capture());
        DiagnosisAnswerEntity entity = captor.getValue();
        assertThat(entity.getExplanation()).hasSize(AnswerTextGuard.MAX_EXPLANATION_LENGTH);
        assertThat(entity.getEvidenceGaps()).contains(AnswerTextGuard.EXPLANATION_TRUNCATED);
    }

    @Test
    @DisplayName("answer 写入异常时返回 false 且不抛出")
    void returnsFalseWhenInsertFails() {
        when(questionMapper.selectById("q-fail")).thenReturn(null);
        when(answerMapper.insert(any())).thenThrow(new RuntimeException("insert boom"));

        boolean persisted = service.persist(
                "q-fail",
                new AskRequest("question", null, null, "JAVA", null),
                "op-1",
                answer("q-fail", "short"),
                "NOT_STREAMED");

        assertThat(persisted).isFalse();
    }

    @Test
    @DisplayName("questionId 已存在时跳过重复持久化")
    void skipsDuplicateQuestion() {
        when(questionMapper.selectById("q-dup"))
                .thenReturn(new com.cloudlabcopilot.diagnosis.infrastructure.entity.DiagnosisQuestionEntity());

        boolean persisted = service.persist(
                "q-dup",
                new AskRequest("question", null, null, "JAVA", null),
                "op-1",
                answer("q-dup", "short"),
                "NOT_STREAMED");

        assertThat(persisted).isTrue();
    }

    private static AnswerView answer(String questionId, String explanation) {
        return new AnswerView(
                questionId,
                "KNOWLEDGE_FALLBACK",
                "restate",
                explanation,
                List.of(),
                new NextStepView("action", "observe", "LOW", List.of()),
                List.of(),
                "LOW",
                "reason",
                List.of("g1"),
                "notice",
                "JAVA",
                "PARTIAL",
                null);
    }
}
