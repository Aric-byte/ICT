package com.cloudlabcopilot.diagnosis.application;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.cloudlabcopilot.diagnosis.infrastructure.entity.DiagnosisCitationEntity;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisCitationMapper;

@Service
public class DiagnosisCitationWriter {

    private final DiagnosisCitationMapper citationMapper;

    public DiagnosisCitationWriter(DiagnosisCitationMapper citationMapper) {
        this.citationMapper = citationMapper;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(DiagnosisCitationEntity citation) {
        citationMapper.insert(citation);
    }
}
