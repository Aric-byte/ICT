package com.cloudlabcopilot.diagnosis.infrastructure.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.common.security.SensitiveContentDetector;
import com.cloudlabcopilot.diagnosis.domain.model.MaskedEnvironmentItem;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadResult;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextQuery;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;
import com.cloudlabcopilot.lab.domain.port.LabSnapshot;
import com.cloudlabcopilot.lab.domain.port.LabSnapshotQueryPort;
import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot;
import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot.EnvironmentSnapshot;
import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot.RecordSnapshot;
import com.cloudlabcopilot.session.domain.port.SessionContextReadPort;

@DisplayName("跨模块会话上下文适配器脱敏与裁剪")
class SessionContextQueryAdapterTest {

    private SessionContextReadPort readPort;
    private LabSnapshotQueryPort labPort;
    private DiagnosisProperties properties;
    private SessionContextQueryAdapter adapter;

    @BeforeEach
    void setUp() {
        readPort = mock(SessionContextReadPort.class);
        labPort = mock(LabSnapshotQueryPort.class);
        properties = new DiagnosisProperties();
        adapter = new SessionContextQueryAdapter(readPort, labPort, new SensitiveContentDetector(), properties);
    }

    @Test
    @DisplayName("敏感键与敏感值 100% 掩码，普通值保留并截断")
    void masksSensitiveValues() {
        givenSnapshot(List.of(
                new EnvironmentSnapshot("DB_PASSWORD", "supersecret"),
                new EnvironmentSnapshot("API_TOKEN", "abc"),
                new EnvironmentSnapshot("JAVA_HOME", "/opt/jdk")));
        givenLab("LAB-1");

        Optional<SessionContextLoadResult> result = adapter.load(new SessionContextQuery("s-1", null, "op-1"));

        assertThat(result).isPresent();
        List<MaskedEnvironmentItem> env = result.get().facts().environmentItems();
        assertThat(env).extracting(MaskedEnvironmentItem::envKey).contains("DB_PASSWORD", "API_TOKEN", "JAVA_HOME");
        assertThat(env.stream()
                        .filter(i -> "DB_PASSWORD".equals(i.envKey()))
                        .findFirst()
                        .orElseThrow()
                        .maskedValue())
                .isEqualTo("****");
        assertThat(env.stream()
                        .filter(i -> "API_TOKEN".equals(i.envKey()))
                        .findFirst()
                        .orElseThrow()
                        .maskedValue())
                .isEqualTo("****");
        assertThat(env.stream()
                        .filter(i -> "JAVA_HOME".equals(i.envKey()))
                        .findFirst()
                        .orElseThrow()
                        .maskedValue())
                .isEqualTo("/opt/jdk");
    }

    @Test
    @DisplayName("环境项最多 20 条、执行记录最多 5 条")
    void trimsLimits() {
        List<EnvironmentSnapshot> env = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            env.add(new EnvironmentSnapshot("KEY_" + i, "v" + i));
        }
        List<RecordSnapshot> records = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            records.add(new RecordSnapshot("r" + i, "STEP_COMPLETED", "summary" + i, i, "2026-01-01T00:00:00Z"));
        }
        givenSnapshot(env, records);
        givenLab("LAB-1");

        Optional<SessionContextLoadResult> result = adapter.load(new SessionContextQuery("s-1", null, "op-1"));

        assertThat(result).isPresent();
        assertThat(result.get().facts().environmentItems()).hasSizeLessThanOrEqualTo(20);
        assertThat(result.get().facts().recentRecords()).hasSizeLessThanOrEqualTo(5);
    }

    @Test
    @DisplayName("labCode 与会话所属不一致时视为不可用")
    void labCodeMismatchUnavailable() {
        givenSnapshot(List.of());
        givenLab("LAB-ACTUAL");

        Optional<SessionContextLoadResult> result = adapter.load(new SessionContextQuery("s-1", "LAB-OTHER", "op-1"));

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("越权或不存在返回 empty")
    void ownershipEmpty() {
        when(readPort.loadOwnedSnapshot(any(), any())).thenReturn(Optional.empty());

        Optional<SessionContextLoadResult> result = adapter.load(new SessionContextQuery("s-1", null, "op-1"));

        assertThat(result).isEmpty();
    }

    @Test
    @DisplayName("内部异常自消化为 empty")
    void internalExceptionSwallowed() {
        when(readPort.loadOwnedSnapshot(any(), any())).thenThrow(new RuntimeException("boom"));

        Optional<SessionContextLoadResult> result = adapter.load(new SessionContextQuery("s-1", null, "op-1"));

        assertThat(result).isEmpty();
    }

    private void givenSnapshot(List<EnvironmentSnapshot> env) {
        givenSnapshot(env, List.of());
    }

    private void givenSnapshot(List<EnvironmentSnapshot> env, List<RecordSnapshot> records) {
        when(readPort.loadOwnedSnapshot(any(), any()))
                .thenReturn(Optional.of(
                        new SessionContextSnapshot("s-1", 1L, 1, "IN_PROGRESS", 2, 5, List.of(1), env, records)));
    }

    private void givenLab(String labCode) {
        when(labPort.loadPublishedSnapshot(any(), anyInt()))
                .thenReturn(new LabSnapshot(1L, 1L, 1, "objective", List.of(), List.of(), 5, "实验一", labCode));
    }
}
