package com.cloudlabcopilot.diagnosis.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.domain.model.ContextCompleteness;
import com.cloudlabcopilot.diagnosis.domain.model.ContextFactType;
import com.cloudlabcopilot.diagnosis.domain.model.ContextUnavailableReason;
import com.cloudlabcopilot.diagnosis.domain.model.MaskedEnvironmentItem;
import com.cloudlabcopilot.diagnosis.domain.model.RecentRecord;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextFacts;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadOutcome;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadResult;
import com.cloudlabcopilot.diagnosis.domain.port.SessionContextQueryPort;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;

@DisplayName("会话上下文装载与完整度判定")
class SessionContextLoaderTest {

    private SessionContextQueryPort queryPort;
    private DiagnosisProperties properties;
    private SessionContextLoader loader;

    @BeforeEach
    void setUp() {
        queryPort = mock(SessionContextQueryPort.class);
        properties = new DiagnosisProperties();
        properties.getSessionContext().setTimeoutMs(200);
        loader = new SessionContextLoader(queryPort, properties);
    }

    @Test
    @DisplayName("无 sessionId 时返回 NONE 且不触发装载")
    void noneWhenNoSessionId() {
        SessionContextLoadOutcome outcome = loader.load(new AskRequest("q", null, null, "JAVA", null), "op-1");

        assertThat(outcome.completeness()).isEqualTo(ContextCompleteness.NONE);
        assertThat(outcome.facts()).isNull();
        assertThat(outcome.unavailableReason()).isNull();
    }

    @Test
    @DisplayName("sessionId 格式非法时降级 NONE + UNAVAILABLE")
    void noneWhenIllegalFormat() {
        SessionContextLoadOutcome outcome = loader.load(new AskRequest("q", null, "bad id!", "JAVA", null), "op-1");

        assertThat(outcome.completeness()).isEqualTo(ContextCompleteness.NONE);
        assertThat(outcome.unavailableReason()).isEqualTo(ContextUnavailableReason.SESSION_CONTEXT_UNAVAILABLE.code());
    }

    @Test
    @DisplayName("四类事实齐全判定 FULL")
    void fullWhenAllFacts() {
        when(queryPort.load(any()))
                .thenReturn(
                        Optional.of(new SessionContextLoadResult(facts("s-1"), EnumSet.allOf(ContextFactType.class))));

        SessionContextLoadOutcome outcome = loader.load(new AskRequest("q", null, "s-1", "JAVA", null), "op-1");

        assertThat(outcome.completeness()).isEqualTo(ContextCompleteness.FULL);
        assertThat(outcome.facts()).isNotNull();
        assertThat(outcome.unavailableReason()).isNull();
    }

    @Test
    @DisplayName("部分事实可用判定 PARTIAL")
    void partialWhenSomeFacts() {
        when(queryPort.load(any()))
                .thenReturn(Optional.of(new SessionContextLoadResult(
                        facts("s-2"), EnumSet.of(ContextFactType.STEP, ContextFactType.ENV))));

        SessionContextLoadOutcome outcome = loader.load(new AskRequest("q", null, "s-2", "JAVA", null), "op-1");

        assertThat(outcome.completeness()).isEqualTo(ContextCompleteness.PARTIAL);
    }

    @Test
    @DisplayName("越权或不存在（empty）降级 NONE + UNAVAILABLE")
    void noneWhenOwnershipEmpty() {
        when(queryPort.load(any())).thenReturn(Optional.empty());

        SessionContextLoadOutcome outcome = loader.load(new AskRequest("q", null, "s-3", "JAVA", null), "op-1");

        assertThat(outcome.completeness()).isEqualTo(ContextCompleteness.NONE);
        assertThat(outcome.unavailableReason()).isEqualTo(ContextUnavailableReason.SESSION_CONTEXT_UNAVAILABLE.code());
    }

    @Test
    @DisplayName("装载超时降级 NONE + UNAVAILABLE")
    void noneWhenTimeout() {
        properties.getSessionContext().setTimeoutMs(50);
        when(queryPort.load(any())).thenAnswer(invocation -> {
            Thread.sleep(500);
            return Optional.of(new SessionContextLoadResult(facts("s-4"), EnumSet.allOf(ContextFactType.class)));
        });

        SessionContextLoadOutcome outcome = loader.load(new AskRequest("q", null, "s-4", "JAVA", null), "op-1");

        assertThat(outcome.completeness()).isEqualTo(ContextCompleteness.NONE);
        assertThat(outcome.unavailableReason()).isEqualTo(ContextUnavailableReason.SESSION_CONTEXT_UNAVAILABLE.code());
    }

    @Test
    @DisplayName("历史完整度值映射为三值")
    void historicalMapping() {
        assertThat(ContextCompleteness.fromStored("COMPLETE")).isEqualTo(ContextCompleteness.FULL);
        assertThat(ContextCompleteness.fromStored("FULL")).isEqualTo(ContextCompleteness.FULL);
        assertThat(ContextCompleteness.fromStored("PARTIAL")).isEqualTo(ContextCompleteness.PARTIAL);
        assertThat(ContextCompleteness.fromStored("unknown")).isEqualTo(ContextCompleteness.NONE);
        assertThat(ContextCompleteness.fromStored(null)).isEqualTo(ContextCompleteness.NONE);
    }

    private static SessionContextFacts facts(String sessionId) {
        return new SessionContextFacts(
                sessionId,
                "LAB-1",
                "实验一",
                "IN_PROGRESS",
                2,
                5,
                List.of(1),
                List.of(new MaskedEnvironmentItem("JAVA_HOME", "/opt/jdk")),
                List.of(new RecentRecord("r1", "STEP_COMPLETED", "完成步骤1", 1, "2026-01-01T00:00:00Z")));
    }
}
