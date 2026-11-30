package com.cloudlabcopilot.diagnosis.domain.model;

public enum ContextCompleteness {
    FULL,
    PARTIAL,
    NONE;

    public static ContextCompleteness fromStored(String raw) {
        if (raw == null || raw.isBlank()) {
            return NONE;
        }
        return switch (raw.trim().toUpperCase()) {
            case "FULL", "COMPLETE" -> FULL;
            case "PARTIAL" -> PARTIAL;
            default -> NONE;
        };
    }
}
