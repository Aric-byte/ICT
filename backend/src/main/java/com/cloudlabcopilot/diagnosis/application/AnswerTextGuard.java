package com.cloudlabcopilot.diagnosis.application;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;

/**
 * 诊断回答落库前的文本裁剪守卫。
 *
 * <p>只裁剪持久化副本，不改变返回给调用方的原文；发生裁剪时向 evidenceGaps 追加稳定标记。
 */
public final class AnswerTextGuard {

    public static final int MAX_EXPLANATION_LENGTH = 200000;
    public static final int MAX_RESTATE_LENGTH = 200;
    public static final int MAX_SAFETY_NOTICE_LENGTH = 1000;

    public static final String EXPLANATION_TRUNCATED = "EXPLANATION_TRUNCATED";
    public static final String RESTATE_TRUNCATED = "RESTATE_TRUNCATED";
    public static final String SAFETY_NOTICE_TRUNCATED = "SAFETY_NOTICE_TRUNCATED";

    public record FieldLimits(int explanation, int restate, int safetyNotice) {

        public static FieldLimits defaults() {
            return new FieldLimits(MAX_EXPLANATION_LENGTH, MAX_RESTATE_LENGTH, MAX_SAFETY_NOTICE_LENGTH);
        }
    }

    public record TruncationOutcome(AnswerView persistedView, List<String> addedGapCodes) {}

    public TruncationOutcome apply(AnswerView answer) {
        return apply(answer, FieldLimits.defaults());
    }

    public TruncationOutcome apply(AnswerView answer, FieldLimits limits) {
        if (answer == null) {
            return new TruncationOutcome(null, List.of());
        }
        List<String> added = new ArrayList<>();
        String explanation = truncate(answer.explanation(), limits.explanation(), EXPLANATION_TRUNCATED, added);
        String restate = truncate(answer.restate(), limits.restate(), RESTATE_TRUNCATED, added);
        String safetyNotice = truncate(answer.safetyNotice(), limits.safetyNotice(), SAFETY_NOTICE_TRUNCATED, added);
        if (added.isEmpty()) {
            return new TruncationOutcome(answer, List.of());
        }
        List<String> gaps = mergeGaps(answer.evidenceGaps(), added);
        AnswerView persisted = new AnswerView(
                answer.questionId(),
                answer.generationStatus(),
                restate,
                explanation,
                answer.causes(),
                answer.nextStep(),
                answer.citations(),
                answer.confidence(),
                answer.confidenceReason(),
                gaps,
                safetyNotice,
                answer.techStack(),
                answer.contextCompleteness(),
                answer.safetyCategory(),
                answer.sessionContext());
        return new TruncationOutcome(persisted, List.copyOf(added));
    }

    private static String truncate(String value, int limit, String code, List<String> added) {
        int effectiveLimit = Math.max(0, limit);
        if (value == null || value.length() <= effectiveLimit) {
            return value;
        }
        added.add(code);
        return value.substring(0, effectiveLimit);
    }

    private static List<String> mergeGaps(List<String> original, List<String> added) {
        LinkedHashSet<String> merged = new LinkedHashSet<>();
        if (original != null) {
            merged.addAll(original);
        }
        merged.addAll(added);
        return List.copyOf(merged);
    }
}
