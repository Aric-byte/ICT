package com.cloudlabcopilot.diagnosis.application;

import java.time.OffsetDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.cloudlabcopilot.common.id.PublicIdGenerator;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.CitationView;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;
import com.cloudlabcopilot.diagnosis.infrastructure.entity.DiagnosisAnswerEntity;
import com.cloudlabcopilot.diagnosis.infrastructure.entity.DiagnosisCitationEntity;
import com.cloudlabcopilot.diagnosis.infrastructure.entity.DiagnosisQuestionEntity;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisAnswerMapper;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisCitationMapper;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisQuestionMapper;

/**
 * 诊断问答持久化：写入 question → answer → citation，失败不阻断回答返回。
 *
 * <p>流式路径由调用方以独立事务调用 {@link #persist(String, AskRequest, String, AnswerView, String)}，
 * 避免在跨模型调用的任务中持有长事务；同步路径保留原有事务语义。
 */
@Service
public class DiagnosisPersistenceService {

    private static final Logger log = LoggerFactory.getLogger(DiagnosisPersistenceService.class);

    private static final String DEFAULT_STREAM_STATE = "NOT_STREAMED";

    private final DiagnosisQuestionMapper questionMapper;
    private final DiagnosisAnswerMapper answerMapper;
    private final DiagnosisProperties properties;
    private final DiagnosisCitationWriter citationWriter;
    private final ObjectMapper objectMapper;
    private final AnswerTextGuard answerTextGuard = new AnswerTextGuard();

    public DiagnosisPersistenceService(
            DiagnosisQuestionMapper questionMapper,
            DiagnosisAnswerMapper answerMapper,
            DiagnosisCitationMapper citationMapper,
            ObjectMapper objectMapper,
            DiagnosisProperties properties,
            DiagnosisCitationWriter citationWriter) {
        this.questionMapper = questionMapper;
        this.answerMapper = answerMapper;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.citationWriter = citationWriter;
    }

    @Transactional
    public boolean persist(String questionId, AskRequest req, String operatorId, AnswerView answer) {
        return persist(questionId, req, operatorId, answer, DEFAULT_STREAM_STATE);
    }

    @Transactional
    public boolean persist(
            String questionId, AskRequest req, String operatorId, AnswerView answer, String streamState) {
        try {
            if (questionMapper.selectById(questionId) != null) {
                log.info("诊断问答已存在，跳过重复持久化: questionId={}", questionId);
                return true;
            }

            AnswerTextGuard.TruncationOutcome truncation = answerTextGuard.apply(answer);
            AnswerView persisted = truncation.persistedView();

            OffsetDateTime now = OffsetDateTime.now();
            DiagnosisQuestionEntity question = new DiagnosisQuestionEntity();
            question.setQuestionId(questionId);
            question.setFollowUpIndex(0);
            question.setOperatorId(operatorId);
            question.setLabCode(req.labCode());
            question.setSessionId(req.sessionId());
            question.setTechStack(answer.techStack());
            question.setQuestionText(req.question());
            question.setPastedText(req.pastedText());
            question.setContextCompleteness(answer.contextCompleteness());
            question.setRetentionExpireAt(now.plusDays(properties.getRetention().getDays()));
            question.setCreatedAt(now);
            questionMapper.insert(question);

            String answerId = PublicIdGenerator.nextId();
            DiagnosisAnswerEntity entity = new DiagnosisAnswerEntity();
            entity.setAnswerId(answerId);
            entity.setQuestionId(questionId);
            entity.setGenerationStatus(answer.generationStatus());
            entity.setStreamState(streamState == null ? DEFAULT_STREAM_STATE : streamState);
            entity.setRestate(persisted.restate());
            entity.setExplanation(persisted.explanation());
            entity.setCauses(writeJson(persisted.causes()));
            entity.setNextSteps(writeJson(persisted.nextStep() == null ? List.of() : List.of(persisted.nextStep())));
            entity.setEvidenceGaps(writeJson(persisted.evidenceGaps()));
            entity.setConfidence(persisted.confidence());
            entity.setSafetyNotice(persisted.safetyNotice());
            entity.setCitationValidatedCount(
                    answer.citations() == null ? 0 : answer.citations().size());
            entity.setCitationInvalidCount(0);
            entity.setCreatedAt(now);
            answerMapper.insert(entity);

            if (answer.citations() != null) {
                int validated = 0;
                for (CitationView citation : answer.citations()) {
                    DiagnosisCitationEntity citationEntity = new DiagnosisCitationEntity();
                    citationEntity.setAnswerId(answerId);
                    citationEntity.setSourceType(citation.sourceType());
                    citationEntity.setSourceRef(citation.sourceRef());
                    citationEntity.setTitle(citation.title());
                    citationEntity.setExcerpt(citation.excerpt());
                    citationEntity.setValid(true);
                    citationEntity.setCreatedAt(now);
                    try {
                        citationWriter.write(citationEntity);
                        validated++;
                    } catch (RuntimeException citationError) {
                        log.warn(
                                "诊断引用写入失败已丢弃: answerId={}, sourceType={}, sourceRef={}, error={}",
                                answerId,
                                citation.sourceType(),
                                citation.sourceRef(),
                                citationError.getMessage());
                    }
                }
                if (validated != entity.getCitationValidatedCount()) {
                    entity.setCitationValidatedCount(validated);
                    answerMapper.updateById(entity);
                }
            }
            return true;
        } catch (Exception e) {
            log.error("诊断问答持久化失败: questionId={}, streamState={}", questionId, streamState, e);
            if (TransactionSynchronizationManager.isActualTransactionActive()) {
                TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            }
            return false;
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "[]";
        }
    }
}
