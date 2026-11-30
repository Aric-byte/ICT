package com.cloudlabcopilot.diagnosis.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CitationView;
import com.cloudlabcopilot.diagnosis.domain.model.ContextCompleteness;
import com.cloudlabcopilot.diagnosis.domain.model.MaskedEnvironmentItem;
import com.cloudlabcopilot.diagnosis.domain.model.RecentRecord;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextFacts;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadOutcome;

@DisplayName("CONTEXT_FACT 证据引用构建与 sourceRef 唯一性")
class ContextCitationBuilderTest {

    private final ContextCitationBuilder builder = new ContextCitationBuilder();

    @Test
    @DisplayName("NONE 时不生成任何引用")
    void noCitationsWhenNone() {
        SessionContextLoadOutcome outcome = SessionContextLoadOutcome.none("s-1", "SESSION_CONTEXT_UNAVAILABLE");

        assertThat(builder.build(outcome)).isEmpty();
    }

    @Test
    @DisplayName("FULL 生成不超过 3 条且 sourceRef 互不相同")
    void uniqueSourceRefs() {
        SessionContextFacts facts = new SessionContextFacts(
                "s-1",
                "LAB-1",
                "实验一",
                "IN_PROGRESS",
                2,
                5,
                List.of(1),
                List.of(
                        new MaskedEnvironmentItem("JAVA_HOME", "/opt/jdk"),
                        new MaskedEnvironmentItem("MYSQL_HOST", "127.0.0.1")),
                List.of(new RecentRecord("r1", "STEP_COMPLETED", "完成步骤1", 1, "2026-01-01T00:00:00Z")));
        SessionContextLoadOutcome outcome = new SessionContextLoadOutcome(ContextCompleteness.FULL, "s-1", facts, null);

        List<CitationView> citations = builder.build(outcome);

        assertThat(citations).isNotEmpty();
        assertThat(citations.size()).isLessThanOrEqualTo(3);
        assertThat(citations).allMatch(c -> "CONTEXT_FACT".equals(c.sourceType()));
        assertThat(citations.stream().map(CitationView::sourceRef).distinct().count())
                .isEqualTo(citations.size());
    }

    @Test
    @DisplayName("不同环境项生成不同的 env sourceRef")
    void differentEnvDistinctRefs() {
        SessionContextFacts facts = new SessionContextFacts(
                "s-2",
                null,
                null,
                null,
                null,
                null,
                List.of(),
                List.of(
                        new MaskedEnvironmentItem("JAVA_HOME", "/opt/jdk"),
                        new MaskedEnvironmentItem("GRADLE_HOME", "/opt/gradle")),
                List.of());
        SessionContextLoadOutcome outcome =
                new SessionContextLoadOutcome(ContextCompleteness.PARTIAL, "s-2", facts, null);

        List<CitationView> citations = builder.build(outcome);

        assertThat(citations)
                .extracting(CitationView::sourceRef)
                .contains("session:s-2:env:JAVA_HOME", "session:s-2:env:GRADLE_HOME");
    }
}
