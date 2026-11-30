package com.cloudlabcopilot.lab.domain.port;

import java.util.List;

import com.cloudlabcopilot.lab.domain.model.LabStep;
import com.cloudlabcopilot.lab.domain.model.Precondition;

public record LabSnapshot(
        Long labId,
        Long versionId,
        int versionNo,
        String objective,
        List<LabStep> steps,
        List<Precondition> preconditions,
        int totalSteps,
        String labName,
        String labCode) {}
