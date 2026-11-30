package com.cloudlabcopilot.diagnosis.application;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CitationView;
import com.cloudlabcopilot.diagnosis.domain.model.ContextCompleteness;
import com.cloudlabcopilot.diagnosis.domain.model.MaskedEnvironmentItem;
import com.cloudlabcopilot.diagnosis.domain.model.RecentRecord;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextFacts;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadOutcome;

@Component
public class ContextCitationBuilder {

    private static final String CONTEXT_FACT = "CONTEXT_FACT";
    private static final int MAX_CONTEXT_CITATIONS = 3;
    private static final int MAX_EXCERPT = 200;

    public List<CitationView> build(SessionContextLoadOutcome outcome) {
        if (outcome == null || outcome.completeness() == ContextCompleteness.NONE || outcome.facts() == null) {
            return List.of();
        }
        SessionContextFacts facts = outcome.facts();
        String sessionId = facts.sessionId();
        Map<String, CitationView> deduped = new LinkedHashMap<>();

        if (facts.experimentName() != null && !facts.experimentName().isBlank()) {
            add(
                    deduped,
                    new CitationView(
                            CONTEXT_FACT, "session:" + sessionId + ":lab", "实验信息", truncate(facts.experimentName())));
        }
        if (facts.currentStepNo() != null && facts.totalSteps() != null) {
            add(
                    deduped,
                    new CitationView(
                            CONTEXT_FACT,
                            "session:" + sessionId + ":step",
                            "实验步骤进度",
                            truncate("当前步骤 " + facts.currentStepNo() + "/" + facts.totalSteps() + "，已完成 "
                                    + facts.completedStepCount() + " 步")));
        }
        if (facts.environmentItems() != null) {
            for (MaskedEnvironmentItem item : facts.environmentItems()) {
                if (deduped.size() >= MAX_CONTEXT_CITATIONS) {
                    break;
                }
                add(
                        deduped,
                        new CitationView(
                                CONTEXT_FACT,
                                "session:" + sessionId + ":env:" + item.envKey(),
                                "环境项：" + item.envKey(),
                                truncate(item.maskedValue())));
            }
        }
        if (facts.recentRecords() != null) {
            for (RecentRecord record : facts.recentRecords()) {
                if (deduped.size() >= MAX_CONTEXT_CITATIONS) {
                    break;
                }
                add(
                        deduped,
                        new CitationView(
                                CONTEXT_FACT,
                                "session:" + sessionId + ":record:" + record.recordId(),
                                "最近执行记录",
                                truncate(record.summary())));
            }
        }
        return new ArrayList<>(deduped.values());
    }

    private void add(Map<String, CitationView> deduped, CitationView citation) {
        if (deduped.size() >= MAX_CONTEXT_CITATIONS) {
            return;
        }
        String key = citation.sourceType() + "|" + citation.sourceRef();
        deduped.putIfAbsent(key, citation);
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() > MAX_EXCERPT ? value.substring(0, MAX_EXCERPT) : value;
    }
}
