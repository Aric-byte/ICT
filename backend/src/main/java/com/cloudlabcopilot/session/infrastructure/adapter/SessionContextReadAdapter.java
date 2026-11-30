package com.cloudlabcopilot.session.infrastructure.adapter;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.cloudlabcopilot.session.domain.model.ExecutionSession;
import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot;
import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot.EnvironmentSnapshot;
import com.cloudlabcopilot.session.domain.model.SessionContextSnapshot.RecordSnapshot;
import com.cloudlabcopilot.session.domain.model.SessionStatus;
import com.cloudlabcopilot.session.domain.port.SessionContextReadPort;
import com.cloudlabcopilot.session.infrastructure.converter.SessionConverter;
import com.cloudlabcopilot.session.infrastructure.entity.EnvironmentItemEntity;
import com.cloudlabcopilot.session.infrastructure.entity.ExecutionRecordEntity;
import com.cloudlabcopilot.session.infrastructure.entity.SessionEntity;
import com.cloudlabcopilot.session.infrastructure.entity.StepProgressEntity;
import com.cloudlabcopilot.session.infrastructure.mapper.EnvironmentItemMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.ExecutionRecordMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.SessionMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.StepProgressMapper;

@Component
public class SessionContextReadAdapter implements SessionContextReadPort {

    private final SessionMapper sessionMapper;
    private final StepProgressMapper stepProgressMapper;
    private final EnvironmentItemMapper environmentItemMapper;
    private final ExecutionRecordMapper executionRecordMapper;
    private final SessionConverter converter;

    public SessionContextReadAdapter(
            SessionMapper sessionMapper,
            StepProgressMapper stepProgressMapper,
            EnvironmentItemMapper environmentItemMapper,
            ExecutionRecordMapper executionRecordMapper,
            SessionConverter converter) {
        this.sessionMapper = sessionMapper;
        this.stepProgressMapper = stepProgressMapper;
        this.environmentItemMapper = environmentItemMapper;
        this.executionRecordMapper = executionRecordMapper;
        this.converter = converter;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<SessionContextSnapshot> loadOwnedSnapshot(String sessionId, String operatorId) {
        if (sessionId == null || sessionId.isBlank()) {
            return Optional.empty();
        }
        SessionEntity entity = sessionMapper.selectById(sessionId);
        if (entity == null || operatorId == null || !operatorId.equals(entity.getOperatorId())) {
            return Optional.empty();
        }
        ExecutionSession session = converter.toDomain(entity);

        List<Integer> completedSteps = stepProgressMapper
                .selectList(new LambdaQueryWrapper<StepProgressEntity>()
                        .eq(StepProgressEntity::getSessionId, sessionId)
                        .orderByAsc(StepProgressEntity::getStepNo))
                .stream()
                .map(StepProgressEntity::getStepNo)
                .distinct()
                .toList();

        List<EnvironmentSnapshot> environmentItems = environmentItemMapper
                .selectList(new LambdaQueryWrapper<EnvironmentItemEntity>()
                        .eq(EnvironmentItemEntity::getSessionId, sessionId)
                        .orderByAsc(EnvironmentItemEntity::getCapturedAt))
                .stream()
                .map(e -> new EnvironmentSnapshot(e.getEnvKey(), e.getEnvValue()))
                .toList();

        List<RecordSnapshot> recentRecords = executionRecordMapper
                .selectList(new LambdaQueryWrapper<ExecutionRecordEntity>()
                        .eq(ExecutionRecordEntity::getSessionId, sessionId)
                        .orderByDesc(ExecutionRecordEntity::getOccurredAt)
                        .orderByDesc(ExecutionRecordEntity::getId)
                        .last("limit 20"))
                .stream()
                .map(r -> new RecordSnapshot(
                        r.getRecordId(),
                        r.getEventType(),
                        r.getSummary(),
                        r.getStepNo(),
                        r.getOccurredAt() == null ? null : r.getOccurredAt().toString()))
                .toList();

        return Optional.of(new SessionContextSnapshot(
                session.getSessionId(),
                session.getLabId(),
                session.getVersionNo(),
                resolveLabel(session),
                session.getCurrentStepNo(),
                session.getTotalSteps(),
                completedSteps,
                environmentItems,
                recentRecords));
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
}
