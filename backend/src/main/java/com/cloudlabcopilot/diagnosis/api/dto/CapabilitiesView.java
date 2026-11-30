package com.cloudlabcopilot.diagnosis.api.dto;

import java.util.List;

public record CapabilitiesView(
        String provider, boolean configured, String status, String streamVersion, List<String> events, String note) {}
