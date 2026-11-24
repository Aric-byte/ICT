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
public class StepProgress {

    private Long id;
    private String sessionId;
    private int stepNo;
    private int attemptNo;
    private OffsetDateTime completedAt;
    private String completedBy;
    private String note;
}
