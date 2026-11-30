package com.cloudlabcopilot.diagnosis.infrastructure.adapter;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.cloudlabcopilot.common.security.SensitiveContentDetector;
import com.cloudlabcopilot.diagnosis.domain.model.ContextFactType;
import com.cloudlabcopilot.diagnosis.domain.model.MaskedEnvironmentItem;
import com.cloudlabcopilot.diagnosis.domain.model.RecentRecord;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextFacts;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextLoadResult;
import com.cloudlabcopilot.diagnosis.domain.model.SessionContextQuery;
import com.cloudlabcopilot.diagnosis.domain.port.SessionContextQueryPort;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;
import com.cloudlabcopilot.lab.domain.port.LabSnapshot;
import com.cloudlabcopilot.lab.domain.port.LabSnapshotQueryPort;
import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot;
import com.cloudlabcopilot.session.domain.port.SessionContextReadPort;

@Component
public class SessionContextQueryAdapter implements SessionContextQueryPort {

    private static final String MASK = "****";

    private final SessionContextReadPort sessionContextReadPort;
    private final LabSnapshotQueryPort labSnapshotQueryPort;
    private final SensitiveContentDetector sensitiveContentDetector;
    private final DiagnosisProperties properties;

    public SessionContextQueryAdapter(
            SessionContextReadPort sessionContextReadPort,
            LabSnapshotQueryPort labSnapshotQueryPort,
            SensitiveContentDetector sensitiveContentDetector,
            DiagnosisProperties properties) {
        this.sessionContextReadPort = sessionContextReadPort;
        this.labSnapshotQueryPort = labSnapshotQueryPort;
        this.sensitiveContentDetector = sensitiveContentDetector;
        this.properties = properties;
    }

    @Override
    public Optional<SessionContextLoadResult> load(SessionContextQuery query) {
        try {
            if (query == null || query.sessionId() == null || query.sessionId().isBlank()) {
                return Optional.empty();
            }
            Optional<SessionContextSnapshot> snapshotOpt =
                    sessionContextReadPort.loadOwnedSnapshot(query.sessionId(), query.operatorId());
            if (snapshotOpt.isEmpty()) {
                return Optional.empty();
            }
            SessionContextSnapshot snapshot = snapshotOpt.get();
            Set<ContextFactType> available = EnumSet.noneOf(ContextFactType.class);

            String labName = null;
            String labCode = null;
            try {
                LabSnapshot lab = labSnapshotQueryPort.loadPublishedSnapshot(
                        snapshot.labId(), snapshot.versionNo() == null ? 0 : snapshot.versionNo());
                labName = lab.labName();
                labCode = lab.labCode();
                available.add(ContextFactType.LAB);
            } catch (RuntimeException e) {
                available.remove(ContextFactType.LAB);
            }

            if (query.labCode() != null
                    && !query.labCode().isBlank()
                    && labCode != null
                    && !labCode.equals(query.labCode())) {
                return Optional.empty();
            }

            List<Integer> completedSteps = snapshot.completedSteps() == null ? List.of() : snapshot.completedSteps();
            available.add(ContextFactType.STEP);

            List<MaskedEnvironmentItem> environmentItems = maskEnvironment(snapshot.environmentItems());
            available.add(ContextFactType.ENV);

            List<RecentRecord> recentRecords = trimRecords(snapshot.recentRecords());
            available.add(ContextFactType.RECORD);

            SessionContextFacts facts = new SessionContextFacts(
                    snapshot.sessionId(),
                    labCode,
                    labName,
                    snapshot.stateLabel(),
                    snapshot.currentStepNo(),
                    snapshot.totalSteps(),
                    completedSteps,
                    environmentItems,
                    recentRecords);
            return Optional.of(new SessionContextLoadResult(facts, available));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private List<MaskedEnvironmentItem> maskEnvironment(List<SessionContextSnapshot.EnvironmentSnapshot> items) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }
        int maxItems = Math.max(0, properties.getSessionContext().getMaxEnvItems());
        Map<String, MaskedEnvironmentItem> deduped = new LinkedHashMap<>();
        for (SessionContextSnapshot.EnvironmentSnapshot item : items) {
            if (deduped.size() >= maxItems) {
                break;
            }
            if (item.key() == null || item.key().isBlank() || deduped.containsKey(item.key())) {
                continue;
            }
            deduped.put(item.key(), new MaskedEnvironmentItem(item.key(), maskValue(item.key(), item.value())));
        }
        return new ArrayList<>(deduped.values());
    }

    private String maskValue(String key, String value) {
        if (sensitiveContentDetector.detectKey(key).hit()
                || (value != null && sensitiveContentDetector.detect(value).hit())) {
            return MASK;
        }
        return truncate(value, Math.max(0, properties.getSessionContext().getMaxValueLength()));
    }

    private List<RecentRecord> trimRecords(List<SessionContextSnapshot.RecordSnapshot> records) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        int maxRecords = Math.max(0, properties.getSessionContext().getMaxRecentRecords());
        return records.stream()
                .limit(maxRecords)
                .map(r -> new RecentRecord(r.recordId(), r.eventType(), r.summary(), r.stepNo(), r.occurredAt()))
                .toList();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() > max ? value.substring(0, max) : value;
    }
}
