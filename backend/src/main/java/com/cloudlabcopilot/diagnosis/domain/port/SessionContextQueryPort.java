package com.cloudlabcopilot.diagnosis.domain.port;

import java.util.Optional;

import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadResult;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextQuery;

public interface SessionContextQueryPort {

    Optional<SessionContextLoadResult> load(SessionContextQuery query);
}
