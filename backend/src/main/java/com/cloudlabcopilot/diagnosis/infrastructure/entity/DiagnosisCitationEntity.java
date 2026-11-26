package com.cloudlabcopilot.diagnosis.infrastructure.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("diagnosis_citation")
public class DiagnosisCitationEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String answerId;
    private Integer causeIndex;
    private String sourceType;
    private String sourceRef;
    private String title;
    private String excerpt;
    private Boolean valid;
    private OffsetDateTime createdAt;
}
