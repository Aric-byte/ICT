package com.cloudlabcopilot.lab.infrastructure.adapter;

import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.cloudlabcopilot.lab.domain.port.LabOwnershipQueryPort;
import com.cloudlabcopilot.lab.infrastructure.entity.LabDefinitionEntity;
import com.cloudlabcopilot.lab.infrastructure.mapper.LabDefinitionMapper;

@Component
public class LabOwnershipQueryAdapter implements LabOwnershipQueryPort {

    private final LabDefinitionMapper definitionMapper;

    public LabOwnershipQueryAdapter(LabDefinitionMapper definitionMapper) {
        this.definitionMapper = definitionMapper;
    }

    @Override
    public boolean existsOwnedLab(String operatorId, Long labId) {
        if (operatorId == null || operatorId.isBlank() || labId == null) {
            return false;
        }
        Long count = definitionMapper.selectCount(new LambdaQueryWrapper<LabDefinitionEntity>()
                .eq(LabDefinitionEntity::getId, labId)
                .eq(LabDefinitionEntity::getOwnerId, operatorId));
        return count != null && count > 0;
    }
}
