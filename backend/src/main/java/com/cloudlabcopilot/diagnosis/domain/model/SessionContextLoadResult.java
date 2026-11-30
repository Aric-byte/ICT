package com.cloudlabcopilot.diagnosis.domain.model;

import java.util.Set;

public record SessionContextLoadResult(SessionContextFacts facts, Set<ContextFactType> availableFacts) {}
