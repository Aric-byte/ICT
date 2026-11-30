package com.cloudlabcopilot.diagnosis.domain.model;

import java.util.List;

public record SessionContextFacts(
        String sessionId,
        String labCode,
        String experimentName,
        String stateLabel,
        Integer currentStepNo,
        Integer totalSteps,
        List<Integer> completedSteps,
        List<MaskedEnvironmentItem> environmentItems,
        List<RecentRecord> recentRecords) {

    public int completedStepCount() {
        return completedSteps == null ? 0 : completedSteps.size();
    }

    public int environmentItemCount() {
        return environmentItems == null ? 0 : environmentItems.size();
    }

    public int recentRecordCount() {
        return recentRecords == null ? 0 : recentRecords.size();
    }
}
