package com.cloudlabcopilot.lab.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import com.cloudlabcopilot.lab.api.dto.LabDtos.StartEligibilityView;
import com.cloudlabcopilot.lab.domain.model.LabStatus;
import com.cloudlabcopilot.lab.domain.port.LabUsageQueryPort;
import com.cloudlabcopilot.lab.infrastructure.converter.LabConverter;
import com.cloudlabcopilot.lab.infrastructure.entity.LabDefinitionEntity;
import com.cloudlabcopilot.lab.infrastructure.mapper.LabDefinitionMapper;
import com.cloudlabcopilot.lab.infrastructure.mapper.LabPreconditionMapper;
import com.cloudlabcopilot.lab.infrastructure.mapper.LabStepMapper;
import com.cloudlabcopilot.lab.infrastructure.mapper.LabVersionMapper;

@DisplayName("资格预检活跃会话 Port")
class LabEligibilityActiveSessionTest {

    @SuppressWarnings("unchecked")
    private LabQueryService service(ObjectProvider<LabUsageQueryPort> provider) {
        LabDefinitionMapper definitionMapper = mock(LabDefinitionMapper.class);
        LabDefinitionEntity entity = new LabDefinitionEntity();
        entity.setId(9L);
        entity.setLabCode("L-ACTIVE");
        entity.setStatus(LabStatus.PUBLISHED.name());
        entity.setEffectiveVersionNo(null);
        when(definitionMapper.selectOne(any())).thenReturn(entity);
        return new LabQueryService(
                definitionMapper,
                mock(LabVersionMapper.class),
                mock(LabStepMapper.class),
                mock(LabPreconditionMapper.class),
                mock(LabConverter.class),
                provider);
    }

    @Test
    @DisplayName("Port 缺失时返回 null 且不影响可开始判定")
    @SuppressWarnings("unchecked")
    void missingPortReturnsNull() {
        ObjectProvider<LabUsageQueryPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);

        StartEligibilityView view = service(provider).checkEligibility("L-ACTIVE", "u-1");

        assertThat(view.activeSessionId()).isNull();
        assertThat(view.blockReasons()).contains("实验无生效版本");
    }

    @Test
    @DisplayName("Port 有实现时回填活跃会话标识")
    @SuppressWarnings("unchecked")
    void activeSessionIdPropagated() {
        LabUsageQueryPort port = mock(LabUsageQueryPort.class);
        when(port.findActiveSessionId(9L, "u-1")).thenReturn("S-ACTIVE-1");
        ObjectProvider<LabUsageQueryPort> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(port);

        StartEligibilityView view = service(provider).checkEligibility("L-ACTIVE", "u-1");

        assertThat(view.activeSessionId()).isEqualTo("S-ACTIVE-1");
    }
}
