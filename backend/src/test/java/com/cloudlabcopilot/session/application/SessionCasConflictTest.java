package com.cloudlabcopilot.session.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.common.security.SensitiveContentDetector;
import com.cloudlabcopilot.lab.domain.port.LabSnapshotQueryPort;
import com.cloudlabcopilot.session.domain.model.ExecutionSession;
import com.cloudlabcopilot.session.domain.model.SessionStatus;
import com.cloudlabcopilot.session.domain.statemachine.SessionStateMachine;
import com.cloudlabcopilot.session.infrastructure.converter.SessionConverter;
import com.cloudlabcopilot.session.infrastructure.entity.SessionEntity;
import com.cloudlabcopilot.session.infrastructure.mapper.EnvironmentItemMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.ExecutionRecordMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.SessionMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.StateSnapshotMapper;
import com.cloudlabcopilot.session.infrastructure.mapper.StepProgressMapper;

@DisplayName("会话 CAS 冲突不写副作用")
class SessionCasConflictTest {

    @Test
    @DisplayName("casAdvance 返回 0 时抛并发冲突，且不写执行记录与快照")
    void casConflictWritesNothing() {
        SessionMapper sessionMapper = mock(SessionMapper.class);
        StepProgressMapper stepProgressMapper = mock(StepProgressMapper.class);
        ExecutionRecordMapper executionRecordMapper = mock(ExecutionRecordMapper.class);
        StateSnapshotMapper stateSnapshotMapper = mock(StateSnapshotMapper.class);
        SessionConverter converter = mock(SessionConverter.class);
        EnvironmentItemMapper environmentItemMapper = mock(EnvironmentItemMapper.class);
        SensitiveContentDetector detector = mock(SensitiveContentDetector.class);

        SessionEntity entity = new SessionEntity();
        entity.setSessionId("S-CAS-1");
        entity.setLabId(1L);
        entity.setVersionNo(1);
        entity.setOperatorId("u-1");
        entity.setStatus(SessionStatus.IN_PROGRESS.name());
        entity.setCurrentStepNo(1);
        entity.setTotalSteps(3);
        entity.setBlockedFlag(false);
        entity.setRowVersion(0);
        when(sessionMapper.selectById("S-CAS-1")).thenReturn(entity);

        ExecutionSession session = ExecutionSession.builder()
                .sessionId("S-CAS-1")
                .labId(1L)
                .versionNo(1)
                .operatorId("u-1")
                .status(SessionStatus.IN_PROGRESS)
                .currentStepNo(1)
                .totalSteps(3)
                .blockedFlag(false)
                .rowVersion(0)
                .build();
        when(converter.toDomain(entity)).thenReturn(session);
        when(sessionMapper.casAdvance("S-CAS-1", 1, 2)).thenReturn(0);

        SessionAppService service = new SessionAppService(
                sessionMapper,
                stepProgressMapper,
                executionRecordMapper,
                stateSnapshotMapper,
                converter,
                new SessionStateMachine(),
                mock(LabSnapshotQueryPort.class),
                environmentItemMapper,
                detector);

        assertThatThrownBy(() -> service.advance("S-CAS-1", 1, "u-1"))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.CONCURRENT_MODIFICATION));
        verify(executionRecordMapper, never()).insert(any());
        verify(stateSnapshotMapper, never()).insert(any());
        verify(stepProgressMapper, never()).insert(any());
    }
}
