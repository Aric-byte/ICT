package com.cloudlabcopilot.diagnosis.application;

import java.time.OffsetDateTime;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.cloudlabcopilot.common.security.SensitiveContentDetector;
import com.cloudlabcopilot.diagnosis.infrastructure.entity.DiagnosisQuestionEntity;
import com.cloudlabcopilot.diagnosis.infrastructure.mapper.DiagnosisQuestionMapper;

@Service
public class RetentionExportService {

    private static final int MAX_LIMIT = 1000;
    private static final int MAX_CELL_LENGTH = 200;

    private final DiagnosisQuestionMapper questionMapper;
    private final SensitiveContentDetector sensitiveContentDetector;

    public RetentionExportService(
            DiagnosisQuestionMapper questionMapper, SensitiveContentDetector sensitiveContentDetector) {
        this.questionMapper = questionMapper;
        this.sensitiveContentDetector = sensitiveContentDetector;
    }

    @Transactional
    public int purgeExpired() {
        return questionMapper.delete(new LambdaQueryWrapper<DiagnosisQuestionEntity>()
                .lt(DiagnosisQuestionEntity::getRetentionExpireAt, OffsetDateTime.now()));
    }

    public ExportResult export(String operatorId, int limit) {
        int max = Math.max(1, Math.min(limit, MAX_LIMIT));
        Long total = questionMapper.selectCount(new LambdaQueryWrapper<DiagnosisQuestionEntity>()
                .eq(DiagnosisQuestionEntity::getOperatorId, operatorId));
        List<DiagnosisQuestionEntity> list = questionMapper.selectList(new LambdaQueryWrapper<DiagnosisQuestionEntity>()
                .eq(DiagnosisQuestionEntity::getOperatorId, operatorId)
                .orderByDesc(DiagnosisQuestionEntity::getCreatedAt)
                .last("limit " + max));
        boolean truncated = total != null && total > max;

        StringBuilder sb = new StringBuilder("questionId,threadId,techStack,questionText,createdAt\n");
        for (DiagnosisQuestionEntity q : list) {
            sb.append(cell(q.getQuestionId()))
                    .append(',')
                    .append(cell(q.getThreadId()))
                    .append(',')
                    .append(cell(q.getTechStack()))
                    .append(',')
                    .append(cell(q.getQuestionText()))
                    .append(',')
                    .append(cell(
                            q.getCreatedAt() == null ? "" : q.getCreatedAt().toString()))
                    .append('\n');
        }
        int totalCount = total == null ? 0 : total.intValue();
        return new ExportResult(sb.toString(), truncated, totalCount);
    }

    public String exportCsv(String operatorId, int limit) {
        return export(operatorId, limit).content();
    }

    private String cell(String value) {
        String sanitized = value == null ? "" : value;
        sanitized = sanitized.replace("\r", " ").replace("\n", " ");
        if (sensitiveContentDetector.detect(sanitized).hit()) {
            sanitized = "[REDACTED]";
        }
        sanitized = sanitized.replace("\"", "\"\"");
        String trimmed = sanitized.strip();
        if (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0) {
            sanitized = "'" + sanitized;
        }
        return sanitized.length() > MAX_CELL_LENGTH ? sanitized.substring(0, MAX_CELL_LENGTH) : sanitized;
    }
}
