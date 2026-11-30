package com.cloudlabcopilot.session.domain.port;

import java.util.Optional;

import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot;

public interface SessionContextReadPort {

    Optional<SessionContextSnapshot> loadOwnedSnapshot(String sessionId, String operatorId);
}
