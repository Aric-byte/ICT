package com.cloudlabcopilot.diagnosis.domain.model;

public record RecentRecord(String recordId, String eventType, String summary, Integer stepNo, String occurredAt) {}
