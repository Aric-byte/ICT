package com.cloudlabcopilot.session.domain.model;

import java.time.OffsetDateTime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EnvironmentItem {

    private String sessionId;
    private String envKey;
    private String envValue;
    private OffsetDateTime capturedAt;
    private OffsetDateTime updatedAt;
    private int rowVersion;
}
