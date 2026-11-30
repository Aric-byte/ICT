package com.cloudlabcopilot.diagnosis.domain.model;

public enum ContextUnavailableReason {
    SESSION_CONTEXT_UNAVAILABLE;

    public String code() {
        return name();
    }
}
