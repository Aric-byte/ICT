package com.cloudlabcopilot.diagnosis.api.dto;

public record SessionContextSummaryView(
        String sessionId,
        String experimentName,
        Integer currentStepNo,
        Integer totalSteps,
        Integer completedSteps,
        String stateLabel,
        int envItemCount,
        int recentRecordCount,
        String contextCompleteness,
        String unavailableReason) {}
