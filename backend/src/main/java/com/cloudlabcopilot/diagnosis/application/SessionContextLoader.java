package com.cloudlabcopilot.diagnosis.application;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.domain.model.ContextCompleteness;
import com.cloudlabcopilot.diagnosis.domain.model.ContextFactType;
import com.cloudlabcopilot.diagnosis.domain.model.ContextUnavailableReason;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadOutcome;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadResult;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextQuery;
import com.cloudlabcopilot.diagnosis.domain.port.SessionContextQueryPort;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;

@Service
public class SessionContextLoader {

    private static final Logger log = LoggerFactory.getLogger(SessionContextLoader.class);

    private static final Pattern SESSION_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,32}$");
    private static final int TOTAL_FACT_TYPES = ContextFactType.values().length;

    private final SessionContextQueryPort sessionContextQueryPort;
    private final DiagnosisProperties properties;
    private final ExecutorService executor = Executors.newFixedThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "session-context-loader");
        thread.setDaemon(true);
        return thread;
    });

    public SessionContextLoader(SessionContextQueryPort sessionContextQueryPort, DiagnosisProperties properties) {
        this.sessionContextQueryPort = sessionContextQueryPort;
        this.properties = properties;
    }

    public SessionContextLoadOutcome load(AskRequest req, String operatorId) {
        String sessionId = req == null ? null : req.sessionId();
        if (sessionId == null || sessionId.isBlank()) {
            return SessionContextLoadOutcome.none(null, null);
        }
        if (!SESSION_ID_PATTERN.matcher(sessionId).matches()) {
            return SessionContextLoadOutcome.none(
                    sessionId, ContextUnavailableReason.SESSION_CONTEXT_UNAVAILABLE.code());
        }

        int timeoutMs = Math.max(1, properties.getSessionContext().getTimeoutMs());
        Future<Optional<SessionContextLoadResult>> future = null;
        try {
            SessionContextQuery query = new SessionContextQuery(sessionId, req.labCode(), operatorId);
            future = executor.submit(() -> sessionContextQueryPort.load(query));
            Optional<SessionContextLoadResult> result = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            return toOutcome(sessionId, result);
        } catch (TimeoutException e) {
            cancel(future);
            log.warn("会话上下文装载超时: sessionId={}, timeoutMs={}", sessionId, timeoutMs);
            return unavailable(sessionId);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            cancel(future);
            log.warn("会话上下文装载被中断: sessionId={}", sessionId);
            return unavailable(sessionId);
        } catch (Exception e) {
            cancel(future);
            log.warn("会话上下文装载异常: sessionId={}, error={}", sessionId, e.getMessage());
            return unavailable(sessionId);
        }
    }

    private SessionContextLoadOutcome toOutcome(String sessionId, Optional<SessionContextLoadResult> optional) {
        if (optional == null || optional.isEmpty() || optional.get().facts() == null) {
            return unavailable(sessionId);
        }
        SessionContextLoadResult result = optional.get();
        int available =
                result.availableFacts() == null ? 0 : result.availableFacts().size();
        if (available <= 0) {
            return unavailable(sessionId);
        }
        ContextCompleteness completeness =
                available >= TOTAL_FACT_TYPES ? ContextCompleteness.FULL : ContextCompleteness.PARTIAL;
        log.info("会话上下文装载完成: sessionId={}, completeness={}, factGroups={}", sessionId, completeness, available);
        return new SessionContextLoadOutcome(completeness, sessionId, result.facts(), null);
    }

    private SessionContextLoadOutcome unavailable(String sessionId) {
        return SessionContextLoadOutcome.none(sessionId, ContextUnavailableReason.SESSION_CONTEXT_UNAVAILABLE.code());
    }

    private void cancel(Future<?> future) {
        if (future != null) {
            future.cancel(true);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
