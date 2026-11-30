package com.cloudlabcopilot.session.domain.model;

import java.util.List;

public record SessionContextSnapshot(
        String sessionId,
        Long labId,
        Integer versionNo,
        String stateLabel,
        Integer currentStepNo,
        Integer totalSteps,
        List<Integer> completedSteps,
        List<EnvironmentSnapshot> environmentItems,
        List<RecordSnapshot> recentRecords) {

    public record EnvironmentSnapshot(String key, String value) {}

    public record RecordSnapshot(
            String recordId, String eventType, String summary, Integer stepNo, String occurredAt) {}
}
