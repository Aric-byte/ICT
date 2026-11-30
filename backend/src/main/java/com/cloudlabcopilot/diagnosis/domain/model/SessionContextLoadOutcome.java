package com.cloudlabcopilot.diagnosis.domain.model;

public record SessionContextLoadOutcome(
        ContextCompleteness completeness, String sessionId, SessionContextFacts facts, String unavailableReason) {

    public static SessionContextLoadOutcome none(String sessionId, String unavailableReason) {
        return new SessionContextLoadOutcome(ContextCompleteness.NONE, sessionId, null, unavailableReason);
    }

    public boolean hasFacts() {
        return facts != null;
    }
}
