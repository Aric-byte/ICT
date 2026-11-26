package com.cloudlabcopilot.diagnosis.infrastructure.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("diagnosis_answer")
public class DiagnosisAnswerEntity {

    @TableId(type = IdType.INPUT)
    private String answerId;

    private String questionId;
    private String generationStatus;
    private String streamState;
    private String restate;
    private String explanation;
    private String causes;
    private String nextSteps;
    private String evidenceGaps;
    private String confidence;
    private String safetyNotice;
    private String contextDigest;
    private String promptVersion;
    private String modelId;
    private Integer citationValidatedCount;
    private Integer citationInvalidCount;
    private Integer elapsedMs;
    private OffsetDateTime createdAt;
}
