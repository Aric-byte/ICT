package com.cloudlabcopilot.diagnosis.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.NextStepView;

@DisplayName("诊断回答落库文本裁剪守卫")
class AnswerTextGuardTest {

    private final AnswerTextGuard guard = new AnswerTextGuard();

    @Test
    @DisplayName("未超限时不裁剪且不产生标记")
    void keepsWithinLimit() {
        AnswerView answer = answer("restate", "short", "notice");

        AnswerTextGuard.TruncationOutcome outcome = guard.apply(answer);

        assertThat(outcome.persistedView()).isSameAs(answer);
        assertThat(outcome.addedGapCodes()).isEmpty();
    }

    @Test
    @DisplayName("长度等于上限时不裁剪")
    void keepsExactLimit() {
        AnswerView answer = answer("r", "x".repeat(AnswerTextGuard.MAX_EXPLANATION_LENGTH), "n");

        AnswerTextGuard.TruncationOutcome outcome = guard.apply(answer);

        assertThat(outcome.persistedView().explanation()).hasSize(AnswerTextGuard.MAX_EXPLANATION_LENGTH);
        assertThat(outcome.addedGapCodes()).isEmpty();
    }

    @Test
    @DisplayName("解释超限时裁剪到上限并追加标记")
    void truncatesExplanation() {
        AnswerView answer = answer("r", "x".repeat(AnswerTextGuard.MAX_EXPLANATION_LENGTH + 5), "n");

        AnswerTextGuard.TruncationOutcome outcome = guard.apply(answer);

        assertThat(outcome.persistedView().explanation()).hasSize(AnswerTextGuard.MAX_EXPLANATION_LENGTH);
        assertThat(outcome.addedGapCodes()).containsExactly(AnswerTextGuard.EXPLANATION_TRUNCATED);
        assertThat(outcome.persistedView().evidenceGaps()).contains("g1", AnswerTextGuard.EXPLANATION_TRUNCATED);
    }

    @Test
    @DisplayName("restate 与 safetyNotice 同时超限时标记顺序稳定")
    void truncatesMultipleFields() {
        AnswerView answer = answer("r".repeat(201), "short", "n".repeat(1001));

        AnswerTextGuard.TruncationOutcome outcome = guard.apply(answer);

        assertThat(outcome.persistedView().restate()).hasSize(200);
        assertThat(outcome.persistedView().safetyNotice()).hasSize(1000);
        assertThat(outcome.addedGapCodes())
                .containsExactly(AnswerTextGuard.RESTATE_TRUNCATED, AnswerTextGuard.SAFETY_NOTICE_TRUNCATED);
    }

    @Test
    @DisplayName("null 与空值不产生标记")
    void ignoresNullAndEmpty() {
        AnswerView answer = new AnswerView(
                "q",
                "KNOWLEDGE_FALLBACK",
                null,
                null,
                List.of(),
                null,
                List.of(),
                "LOW",
                "r",
                null,
                null,
                "JAVA",
                "PARTIAL",
                null,
                null);

        AnswerTextGuard.TruncationOutcome outcome = guard.apply(answer);

        assertThat(outcome.addedGapCodes()).isEmpty();
        assertThat(outcome.persistedView()).isSameAs(answer);
    }

    private static AnswerView answer(String restate, String explanation, String safetyNotice) {
        return new AnswerView(
                "q1",
                "KNOWLEDGE_FALLBACK",
                restate,
                explanation,
                List.of(),
                new NextStepView("action", "observe", "LOW", List.of()),
                List.of(),
                "LOW",
                "reason",
                List.of("g1"),
                safetyNotice,
                "JAVA",
                "PARTIAL",
                null,
                null);
    }
}
