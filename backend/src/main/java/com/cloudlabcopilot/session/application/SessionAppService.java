package com.cloudlabcopilot.session.application;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.id.PublicIdGenerator;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.common.security.OperatorPrincipal;
import com.cloudlabcopilot.common.security.SensitiveContentDetector;
import com.cloudlabcopilot.lab.domain.port.LabSnapshot;
import com.cloudlabcopilot.lab.domain.port.LabSnapshotQueryPort;
import com.cloudlabcopilot.session.api.dto.SessionDtos.AbandonRequest;
import com.cloudlabcopilot.session.api.dto.SessionDtos.ContextView;
import com.cloudlabcopilot.session.api.dto.SessionDtos.EnvironmentItemView;
import com.cloudlabcopilot.session.api.dto.SessionDtos.EnvironmentRegisterRequest;
import com.cloudlabcopilot.session.api.dto.SessionDtos.SessionListItemView;
import com.cloudlabcopilot.session.api.dto.SessionDtos.SessionView;
import com.cloudlabcopilot.session.api.dto.SessionDtos.StartSessionRequest;
import com.cloudlabcopilot.session.api.dto.SessionDtos.TextSubmitRequest;
import com.cloudlabcopilot.session.api.dto.SessionDtos.TimelineItemView;
import com.cloudlabcopilot.session.domain.model.BlockReasonCategory;
import com.cloudlabcopilot.session.domain.model.EventType;
import com.cloudlabcopilot.session.domain.model.ExecutionSession;
import com.cloudlabcopilot.session.domain.model.RecordResult;
import com.cloudlabcopilot.session.domain.model.RecordSource;
import com.cloudlabcopilot.session.domain.model.SessionStatus;
import com.cloudlabcopilot.session.domain.statemachine.SessionStateMachine;
import com.cloudlabcopilot.session.infrastructure.converter.SessionConverter;
import com.cloudlabcopilot.session.infrastructure.entity.EnvironmentItemEntity;
import com.cloudlabcopilot.session.infrastructure.entity.ExecutionRecordEntity;
import com.cloudlabcopilot.session.infrastructure.entity.SessionEntity;
import com.cloudlabcopilot.session.infrastructure.entity.StateSnapshotEntity;
import com.cloudlabcopilot.session.infrastructure.entity.StepProgressEntity;
import com.cloudlabcopilot.session.infrastructure.mapper.EnvironmentItemMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.ExecutionRecordMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.SessionMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.StateSnapshotMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.StepProgressMapper;

@Service
public class SessionAppService {

    private static final Logger log = LoggerFactory.getLogger(SessionAppService.class);

    private static final int MAX_TEXT_LENGTH = 20000;
    private static final int MAX_ENV_VALUE_LENGTH = 512;

    private final SessionMapper sessionMapper;
    private final StepProgressMapper stepProgressMapper;
    private final ExecutionRecordMapper executionRecordMapper;
    private final StateSnapshotMapper stateSnapshotMapper;
    private final SessionConverter converter;
    private final SessionStateMachine stateMachine;
    private final LabSnapshotQueryPort labSnapshotQueryPort;
    private final EnvironmentItemMapper environmentItemMapper;
    private final SensitiveContentDetector sensitiveContentDetector;

    public SessionAppService(
            SessionMapper sessionMapper,
            StepProgressMapper stepProgressMapper,
            ExecutionRecordMapper executionRecordMapper,
            StateSnapshotMapper stateSnapshotMapper,
            SessionConverter converter,
            SessionStateMachine stateMachine,
            LabSnapshotQueryPort labSnapshotQueryPort,
            EnvironmentItemMapper environmentItemMapper,
            SensitiveContentDetector sensitiveContentDetector) {
        this.sessionMapper = sessionMapper;
        this.stepProgressMapper = stepProgressMapper;
        this.executionRecordMapper = executionRecordMapper;
        this.stateSnapshotMapper = stateSnapshotMapper;
        this.converter = converter;
        this.stateMachine = stateMachine;
        this.labSnapshotQueryPort = labSnapshotQueryPort;
        this.environmentItemMapper = environmentItemMapper;
        this.sensitiveContentDetector = sensitiveContentDetector;
    }

    @Transactional
    public SessionView start(StartSessionRequest req, String operatorId) {
        if (!Boolean.TRUE.equals(req.preconditionConfirmed())) {
            throw new BusinessException(ErrorCode.PRECONDITION_NOT_CONFIRMED);
        }
        LabSnapshot snapshot = labSnapshotQueryPort.loadPublishedSnapshot(req.labId(), req.versionNo());
        if (snapshot.totalSteps() <= 0) {
            throw new BusinessException(ErrorCode.LAB_NOT_STARTABLE);
        }
        long active = sessionMapper.countActive(req.labId(), operatorId);
        if (active > 0) {
            throw new BusinessException(ErrorCode.ACTIVE_SESSION_EXISTS, "已存在活跃会话");
        }
        String sessionId = PublicIdGenerator.nextId();
        OffsetDateTime now = OffsetDateTime.now();
        ExecutionSession session = ExecutionSession.builder()
                .sessionId(sessionId)
                .labId(req.labId())
                .versionId(snapshot.versionId())
                .versionNo(snapshot.versionNo())
                .operatorId(operatorId)
                .status(SessionStatus.IN_PROGRESS)
                .currentStepNo(1)
                .totalSteps(snapshot.totalSteps())
                .blockedFlag(false)
                .startedAt(now)
                .lastActiveAt(now)
                .preconditionConfirmed(true)
                .preconditionConfirmedAt(now)
                .preconditionSnapshot("{}")
                .rowVersion(0)
                .build();
        SessionEntity entity = converter.toEntity(session);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        sessionMapper.insert(entity);
        appendRecord(
                sessionId,
                EventType.SESSION_STARTED,
                operatorId,
                RecordSource.STUDENT,
                1,
                "会话开始",
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                SessionStatus.IN_PROGRESS.name(),
                SessionStatus.IN_PROGRESS.name(),
                1,
                1,
                false,
                "IN_PROGRESS",
                EventType.SESSION_STARTED.name(),
                operatorId);
        return toView(session, false);
    }

    @Transactional
    public SessionView advance(String sessionId, int expectStepNo, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        stateMachine.resolve(session.getStatus(), EventType.STEP_COMPLETED);
        if (expectStepNo > session.getCurrentStepNo()) {
            throw new BusinessException(ErrorCode.STEP_EXPECTATION_AHEAD);
        }
        if (expectStepNo < session.getCurrentStepNo()) {
            return toView(session, true);
        }
        if (session.getCurrentStepNo() > session.getTotalSteps()) {
            throw new BusinessException(ErrorCode.STEP_OUT_OF_RANGE);
        }
        boolean isLastStep = session.getCurrentStepNo() == session.getTotalSteps();
        int next = session.getCurrentStepNo() + 1;
        int rows = sessionMapper.casAdvance(sessionId, expectStepNo, isLastStep ? session.getCurrentStepNo() : next);
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONCURRENT_MODIFICATION);
        }
        int attempt = nextAttempt(sessionId, expectStepNo);
        StepProgressEntity p = new StepProgressEntity();
        p.setSessionId(sessionId);
        p.setStepNo(expectStepNo);
        p.setAttemptNo(attempt);
        p.setCompletedAt(OffsetDateTime.now());
        p.setCompletedBy(operatorId);
        stepProgressMapper.insert(p);
        appendRecord(
                sessionId,
                EventType.STEP_COMPLETED,
                operatorId,
                RecordSource.STUDENT,
                expectStepNo,
                "完成步骤 " + expectStepNo,
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                SessionStatus.IN_PROGRESS.name(),
                SessionStatus.IN_PROGRESS.name(),
                expectStepNo,
                isLastStep ? session.getCurrentStepNo() : next,
                false,
                "IN_PROGRESS",
                EventType.STEP_COMPLETED.name(),
                operatorId);
        if (isLastStep) {
            SessionEntity entity = sessionMapper.selectById(sessionId);
            entity.setStatus(SessionStatus.COMPLETED.name());
            entity.setEndedAt(OffsetDateTime.now());
            entity.setLastActiveAt(OffsetDateTime.now());
            entity.setUpdatedAt(OffsetDateTime.now());
            updateSessionOrThrow(entity);
            appendRecord(
                    sessionId,
                    EventType.SESSION_COMPLETED,
                    "SYSTEM",
                    RecordSource.SYSTEM,
                    session.getTotalSteps(),
                    "会话完成",
                    null,
                    RecordResult.SUCCESS);
            appendSnapshot(
                    sessionId,
                    SessionStatus.IN_PROGRESS.name(),
                    SessionStatus.COMPLETED.name(),
                    session.getTotalSteps(),
                    session.getTotalSteps(),
                    false,
                    "COMPLETED",
                    EventType.SESSION_COMPLETED.name(),
                    operatorId);
        }
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional
    public SessionView rollback(String sessionId, int expectStepNo, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        stateMachine.resolve(session.getStatus(), EventType.STEP_ROLLED_BACK);
        if (expectStepNo != session.getCurrentStepNo()) {
            throw new BusinessException(ErrorCode.STEP_EXPECTATION_AHEAD);
        }
        if (session.getCurrentStepNo() <= 1) {
            throw new BusinessException(ErrorCode.STEP_AT_FIRST);
        }
        int before = session.getCurrentStepNo();
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setCurrentStepNo(before - 1);
        entity.setLastActiveAt(OffsetDateTime.now());
        entity.setUpdatedAt(OffsetDateTime.now());
        updateSessionOrThrow(entity);
        appendRecord(
                sessionId,
                EventType.STEP_ROLLED_BACK,
                operatorId,
                RecordSource.STUDENT,
                expectStepNo,
                "回退步骤 " + expectStepNo,
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                SessionStatus.IN_PROGRESS.name(),
                SessionStatus.IN_PROGRESS.name(),
                before,
                before - 1,
                session.isBlockedFlag(),
                resolveLabel(session),
                EventType.STEP_ROLLED_BACK.name(),
                operatorId);
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional
    public SessionView pause(String sessionId, String reason, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        stateMachine.resolve(session.getStatus(), EventType.PAUSED);
        if (session.isBlockedFlag()) {
            appendRecord(
                    sessionId,
                    EventType.UNBLOCKED,
                    "SYSTEM",
                    RecordSource.SYSTEM,
                    session.getCurrentStepNo(),
                    "暂停时自动解除阻塞",
                    null,
                    RecordResult.SUCCESS);
        }
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setStatus(SessionStatus.PAUSED.name());
        entity.setBlockedFlag(false);
        entity.setBlockReasonCategory(null);
        entity.setPauseReason(reason);
        entity.setUpdatedAt(OffsetDateTime.now());
        updateSessionOrThrow(
                entity,
                new LambdaUpdateWrapper<SessionEntity>()
                        .eq(SessionEntity::getSessionId, sessionId)
                        .set(SessionEntity::getBlockReasonCategory, null));
        appendRecord(
                sessionId,
                EventType.PAUSED,
                operatorId,
                RecordSource.STUDENT,
                session.getCurrentStepNo(),
                "会话暂停",
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                session.getStatus().name(),
                SessionStatus.PAUSED.name(),
                session.getCurrentStepNo(),
                session.getCurrentStepNo(),
                false,
                "PAUSED",
                EventType.PAUSED.name(),
                operatorId);
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional
    public SessionView resume(String sessionId, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        stateMachine.resolve(session.getStatus(), EventType.RESUMED);
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setStatus(SessionStatus.IN_PROGRESS.name());
        entity.setPauseReason(null);
        entity.setLastActiveAt(OffsetDateTime.now());
        entity.setUpdatedAt(OffsetDateTime.now());
        updateSessionOrThrow(
                entity,
                new LambdaUpdateWrapper<SessionEntity>()
                        .eq(SessionEntity::getSessionId, sessionId)
                        .set(SessionEntity::getPauseReason, null));
        appendRecord(
                sessionId,
                EventType.RESUMED,
                operatorId,
                RecordSource.STUDENT,
                session.getCurrentStepNo(),
                "会话恢复",
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                SessionStatus.PAUSED.name(),
                SessionStatus.IN_PROGRESS.name(),
                session.getCurrentStepNo(),
                session.getCurrentStepNo(),
                session.isBlockedFlag(),
                "IN_PROGRESS",
                EventType.RESUMED.name(),
                operatorId);
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional
    public SessionView abandon(String sessionId, AbandonRequest req, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        stateMachine.resolve(session.getStatus(), EventType.SESSION_ABANDONED);
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setStatus(SessionStatus.ABANDONED.name());
        entity.setAbandonReason(req.reason());
        entity.setBlockedFlag(false);
        entity.setBlockReasonCategory(null);
        entity.setEndedAt(OffsetDateTime.now());
        entity.setLastActiveAt(OffsetDateTime.now());
        entity.setUpdatedAt(OffsetDateTime.now());
        updateSessionOrThrow(
                entity,
                new LambdaUpdateWrapper<SessionEntity>()
                        .eq(SessionEntity::getSessionId, sessionId)
                        .set(SessionEntity::getBlockReasonCategory, null));
        appendRecord(
                sessionId,
                EventType.SESSION_ABANDONED,
                operatorId,
                RecordSource.STUDENT,
                session.getCurrentStepNo(),
                "会话放弃",
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                session.getStatus().name(),
                SessionStatus.ABANDONED.name(),
                session.getCurrentStepNo(),
                session.getCurrentStepNo(),
                false,
                "ABANDONED",
                EventType.SESSION_ABANDONED.name(),
                operatorId);
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional
    public void submitText(String sessionId, TextSubmitRequest req, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        if (session.isTerminal()) {
            throw new BusinessException(ErrorCode.TERMINAL_SESSION_IMMUTABLE);
        }
        if (req.text().length() > MAX_TEXT_LENGTH) {
            throw new BusinessException(ErrorCode.TEXT_TOO_LONG);
        }
        appendRecord(
                sessionId,
                EventType.TEXT_SUBMITTED,
                operatorId,
                RecordSource.STUDENT,
                session.getCurrentStepNo(),
                req.summary() == null ? "文本提交" : req.summary(),
                req.text(),
                RecordResult.UNKNOWN);
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setLastActiveAt(OffsetDateTime.now());
        entity.setUpdatedAt(OffsetDateTime.now());
        updateSessionOrThrow(entity);
    }

    @Transactional(readOnly = true)
    public SessionView getStatus(String sessionId, String operatorId) {
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional(readOnly = true)
    public List<TimelineItemView> getTimeline(String sessionId, String operatorId) {
        loadOwned(sessionId, operatorId);
        List<ExecutionRecordEntity> records =
                executionRecordMapper.selectList(new LambdaQueryWrapper<ExecutionRecordEntity>()
                        .eq(ExecutionRecordEntity::getSessionId, sessionId)
                        .orderByAsc(ExecutionRecordEntity::getOccurredAt)
                        .orderByAsc(ExecutionRecordEntity::getId));
        return records.stream()
                .map(r -> new TimelineItemView(
                        r.getRecordId(),
                        r.getEventType(),
                        r.getOccurredAt() == null ? null : r.getOccurredAt().toString(),
                        r.getSummary(),
                        r.getStepNo(),
                        r.getResult()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ContextView getContext(String sessionId, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        LabSnapshot snapshot = labSnapshotQueryPort.loadPublishedSnapshot(session.getLabId(), session.getVersionNo());
        List<Integer> completed = stepProgressMapper
                .selectList(new LambdaQueryWrapper<StepProgressEntity>()
                        .eq(StepProgressEntity::getSessionId, sessionId)
                        .orderByAsc(StepProgressEntity::getStepNo))
                .stream()
                .map(StepProgressEntity::getStepNo)
                .distinct()
                .toList();
        List<ExecutionRecordEntity> recent =
                executionRecordMapper.selectList(new LambdaQueryWrapper<ExecutionRecordEntity>()
                        .eq(ExecutionRecordEntity::getSessionId, sessionId)
                        .orderByDesc(ExecutionRecordEntity::getOccurredAt)
                        .orderByDesc(ExecutionRecordEntity::getId)
                        .last("limit 20"));
        List<TimelineItemView> recentView = recent.stream()
                .map(r -> new TimelineItemView(
                        r.getRecordId(),
                        r.getEventType(),
                        r.getOccurredAt() == null ? null : r.getOccurredAt().toString(),
                        r.getSummary(),
                        r.getStepNo(),
                        r.getResult()))
                .toList();
        return new ContextView(
                session.getSessionId(),
                session.getLabId(),
                session.getVersionNo(),
                snapshot.objective(),
                session.getCurrentStepNo(),
                session.getTotalSteps(),
                completed,
                recentView,
                resolveLabel(session),
                session.isBlockedFlag(),
                isOverdue(session),
                true,
                snapshot.labCode(),
                snapshot.labName());
    }

    @Transactional
    public SessionView block(String sessionId, String category, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        if (session.getStatus() != SessionStatus.IN_PROGRESS) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "仅进行中会话可阻塞");
        }
        BlockReasonCategory reason;
        try {
            reason = BlockReasonCategory.valueOf(category.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_ENUM_VALUE);
        }
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setBlockedFlag(true);
        entity.setBlockReasonCategory(reason.name());
        entity.setLastActiveAt(OffsetDateTime.now());
        entity.setUpdatedAt(OffsetDateTime.now());
        updateSessionOrThrow(entity);
        appendRecord(
                sessionId,
                EventType.BLOCKED,
                operatorId,
                RecordSource.STUDENT,
                session.getCurrentStepNo(),
                "会话阻塞: " + reason.name(),
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                SessionStatus.IN_PROGRESS.name(),
                SessionStatus.IN_PROGRESS.name(),
                session.getCurrentStepNo(),
                session.getCurrentStepNo(),
                true,
                "BLOCKED",
                EventType.BLOCKED.name(),
                operatorId);
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional
    public SessionView unblock(String sessionId, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        if (!session.isBlockedFlag()) {
            return toView(session, true);
        }
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setBlockedFlag(false);
        entity.setBlockReasonCategory(null);
        entity.setLastActiveAt(OffsetDateTime.now());
        entity.setUpdatedAt(OffsetDateTime.now());
        updateSessionOrThrow(
                entity,
                new LambdaUpdateWrapper<SessionEntity>()
                        .eq(SessionEntity::getSessionId, sessionId)
                        .set(SessionEntity::getBlockReasonCategory, null));
        appendRecord(
                sessionId,
                EventType.UNBLOCKED,
                operatorId,
                RecordSource.STUDENT,
                session.getCurrentStepNo(),
                "阻塞已解除",
                null,
                RecordResult.SUCCESS);
        appendSnapshot(
                sessionId,
                SessionStatus.IN_PROGRESS.name(),
                SessionStatus.IN_PROGRESS.name(),
                session.getCurrentStepNo(),
                session.getCurrentStepNo(),
                false,
                resolveLabel(session),
                EventType.UNBLOCKED.name(),
                operatorId);
        return toView(loadOwned(sessionId, operatorId), false);
    }

    @Transactional
    public void registerEnvironment(
            String sessionId, String envKey, EnvironmentRegisterRequest req, String operatorId) {
        ExecutionSession session = loadOwned(sessionId, operatorId);
        if (session.isTerminal()) {
            throw new BusinessException(ErrorCode.TERMINAL_SESSION_IMMUTABLE);
        }
        if (envKey == null || envKey.isBlank() || envKey.length() > 64) {
            throw new BusinessException(ErrorCode.ENV_KEY_INVALID);
        }
        if (sensitiveContentDetector.detectKey(envKey).hit()) {
            throw new BusinessException(ErrorCode.ENV_KEY_SENSITIVE);
        }
        String value = req.value();
        if (value == null || value.isBlank() || value.length() > MAX_ENV_VALUE_LENGTH) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "环境值长度需在 1~" + MAX_ENV_VALUE_LENGTH);
        }
        if (sensitiveContentDetector.detect(value).hit()) {
            throw new BusinessException(ErrorCode.SENSITIVE_CONTENT_REJECTED);
        }
        EnvironmentItemEntity item = environmentItemMapper.selectByKey(sessionId, envKey);
        OffsetDateTime now = OffsetDateTime.now();
        if (item == null) {
            long count = environmentItemMapper.selectCount(
                    new LambdaQueryWrapper<EnvironmentItemEntity>().eq(EnvironmentItemEntity::getSessionId, sessionId));
            if (count >= 20) {
                throw new BusinessException(ErrorCode.ENV_ITEM_LIMIT_REACHED);
            }
            item = new EnvironmentItemEntity();
            item.setSessionId(sessionId);
            item.setEnvKey(envKey);
            item.setEnvValue(value);
            item.setCapturedAt(now);
            item.setUpdatedAt(now);
            item.setRowVersion(0);
            environmentItemMapper.insert(item);
        } else {
            environmentItemMapper.update(
                    null,
                    new LambdaUpdateWrapper<EnvironmentItemEntity>()
                            .eq(EnvironmentItemEntity::getSessionId, sessionId)
                            .eq(EnvironmentItemEntity::getEnvKey, envKey)
                            .set(EnvironmentItemEntity::getEnvValue, value)
                            .set(EnvironmentItemEntity::getUpdatedAt, now));
        }
        appendRecord(
                sessionId,
                EventType.ENVIRONMENT_REGISTERED,
                operatorId,
                RecordSource.STUDENT,
                session.getCurrentStepNo(),
                "登记环境信息: " + envKey,
                null,
                RecordResult.SUCCESS);
        SessionEntity entity = sessionMapper.selectById(sessionId);
        entity.setLastActiveAt(now);
        entity.setUpdatedAt(now);
        updateSessionOrThrow(entity);
    }

    @Transactional(readOnly = true)
    public List<EnvironmentItemView> listEnvironment(String sessionId, String operatorId) {
        loadOwned(sessionId, operatorId);
        return environmentItemMapper
                .selectList(new LambdaQueryWrapper<EnvironmentItemEntity>()
                        .eq(EnvironmentItemEntity::getSessionId, sessionId)
                        .orderByAsc(EnvironmentItemEntity::getCapturedAt))
                .stream()
                .map(e -> new EnvironmentItemView(
                        e.getEnvKey(),
                        e.getEnvValue(),
                        e.getCapturedAt() == null ? null : e.getCapturedAt().toString(),
                        e.getUpdatedAt() == null ? null : e.getUpdatedAt().toString()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SessionListItemView> listForTeaching(OperatorPrincipal op) {
        List<SessionEntity> sessions;
        if (op.role() == OperatorPrincipal.Role.STUDENT) {
            sessions = sessionMapper.selectList(new LambdaQueryWrapper<SessionEntity>()
                    .eq(SessionEntity::getOperatorId, op.operatorId())
                    .orderByDesc(SessionEntity::getStartedAt)
                    .last("limit 100"));
        } else if (op.role() == OperatorPrincipal.Role.INTERNAL) {
            sessions = sessionMapper.selectList(new LambdaQueryWrapper<SessionEntity>()
                    .orderByDesc(SessionEntity::getStartedAt)
                    .last("limit 100"));
        } else {
            sessions = sessionMapper.selectForTeachingByOwner(op.operatorId());
        }
        return sessions.stream()
                .map(e -> new SessionListItemView(
                        e.getSessionId(),
                        e.getLabId(),
                        e.getVersionNo(),
                        e.getStatus(),
                        e.getCurrentStepNo(),
                        e.getTotalSteps(),
                        e.getStartedAt() == null ? null : e.getStartedAt().toString(),
                        e.getLastActiveAt() == null ? null : e.getLastActiveAt().toString()))
                .toList();
    }

    private ExecutionSession loadOwned(String sessionId, String operatorId) {
        SessionEntity entity = sessionMapper.selectById(sessionId);
        if (entity == null) {
            throw new BusinessException(ErrorCode.SESSION_NOT_FOUND);
        }
        if (!operatorId.equals(entity.getOperatorId())) {
            throw new BusinessException(ErrorCode.SESSION_NOT_FOUND);
        }
        return converter.toDomain(entity);
    }

    private void appendRecord(
            String sessionId,
            EventType type,
            String operatorId,
            RecordSource source,
            Integer stepNo,
            String summary,
            String contentText,
            RecordResult result) {
        ExecutionRecordEntity e = new ExecutionRecordEntity();
        e.setRecordId(PublicIdGenerator.nextId());
        e.setSessionId(sessionId);
        e.setEventType(type.name());
        e.setOccurredAt(OffsetDateTime.now());
        e.setOperatorId(operatorId);
        e.setSource(source.name());
        e.setStepNo(stepNo);
        e.setSummary(summary);
        e.setContentText(contentText);
        e.setResult(result.name());
        e.setCreatedAt(OffsetDateTime.now());
        executionRecordMapper.insert(e);
    }

    private int nextAttempt(String sessionId, int stepNo) {
        StepProgressEntity max = stepProgressMapper.selectOne(new LambdaQueryWrapper<StepProgressEntity>()
                .eq(StepProgressEntity::getSessionId, sessionId)
                .eq(StepProgressEntity::getStepNo, stepNo)
                .orderByDesc(StepProgressEntity::getAttemptNo)
                .last("limit 1"));
        return max == null ? 1 : max.getAttemptNo() + 1;
    }

    private boolean isOverdue(ExecutionSession s) {
        return s.getStatus() == SessionStatus.IN_PROGRESS
                && s.getLastActiveAt() != null
                && Duration.between(s.getLastActiveAt(), OffsetDateTime.now()).toHours() >= 24;
    }

    private String resolveLabel(ExecutionSession s) {
        if (s.getStatus() == SessionStatus.COMPLETED) {
            return "COMPLETED";
        }
        if (s.getStatus() == SessionStatus.ABANDONED) {
            return "ABANDONED";
        }
        if (s.getStatus() == SessionStatus.PAUSED) {
            return "PAUSED";
        }
        if (s.isBlockedFlag()) {
            return "BLOCKED";
        }
        return "IN_PROGRESS";
    }

    private void updateSessionOrThrow(SessionEntity entity) {
        int rows = sessionMapper.updateById(entity);
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONCURRENT_MODIFICATION);
        }
    }

    private void updateSessionOrThrow(SessionEntity entity, LambdaUpdateWrapper<SessionEntity> explicit) {
        int rows = sessionMapper.update(entity, explicit);
        if (rows == 0) {
            throw new BusinessException(ErrorCode.CONCURRENT_MODIFICATION);
        }
    }

    private void appendSnapshot(
            String sessionId,
            String statusBefore,
            String statusAfter,
            Integer stepBefore,
            Integer stepAfter,
            boolean blockedAfter,
            String stateLabel,
            String triggerEvent,
            String operatorId) {
        StateSnapshotEntity snapshot = new StateSnapshotEntity();
        snapshot.setSessionId(sessionId);
        snapshot.setStatusBefore(statusBefore);
        snapshot.setStatusAfter(statusAfter);
        snapshot.setStepBefore(stepBefore);
        snapshot.setStepAfter(stepAfter);
        snapshot.setBlockedAfter(blockedAfter);
        snapshot.setStateLabel(stateLabel);
        snapshot.setTriggerEvent(triggerEvent);
        snapshot.setOperatorId(operatorId);
        snapshot.setComputedAt(OffsetDateTime.now());
        stateSnapshotMapper.insert(snapshot);
        log.debug("会话状态快照已落库: sessionId={}, event={}", sessionId, triggerEvent);
    }

    private SessionView toView(ExecutionSession s, boolean duplicated) {
        return new SessionView(
                s.getSessionId(),
                s.getLabId(),
                s.getVersionNo(),
                s.getStatus() == null ? null : s.getStatus().name(),
                resolveLabel(s),
                s.getCurrentStepNo(),
                s.getTotalSteps(),
                s.isBlockedFlag(),
                s.getStartedAt() == null ? null : s.getStartedAt().toString(),
                s.getLastActiveAt() == null ? null : s.getLastActiveAt().toString(),
                isOverdue(s),
                duplicated);
    }
}
