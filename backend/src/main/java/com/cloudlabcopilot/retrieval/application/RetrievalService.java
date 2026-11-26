package com.cloudlabcopilot.retrieval.application;

import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;
import com.cloudlabcopilot.retrieval.domain.RetrievalIntentExtractor;
import com.cloudlabcopilot.retrieval.domain.model.RetrievalHit;
import com.cloudlabcopilot.retrieval.domain.model.RetrievalIntent;
import com.cloudlabcopilot.retrieval.domain.port.RetrievalQueryPort;

@Service
public class RetrievalService implements RetrievalQueryPort {

    private static final Logger log = LoggerFactory.getLogger(RetrievalService.class);

    private static final int SEARCH_LIMIT = 6;

    private final KnowledgeCardQueryPort knowledgeCardQueryPort;
    private final RetrievalIntentExtractor extractor;

    public RetrievalService(KnowledgeCardQueryPort knowledgeCardQueryPort, RetrievalIntentExtractor extractor) {
        this.knowledgeCardQueryPort = knowledgeCardQueryPort;
        this.extractor = extractor;
    }

    @Override
    public List<RetrievalHit> retrieve(String question, String techStack) {
        RetrievalIntent intent = extractor.extract(question, techStack);
        List<KnowledgeCardSearchHit> hits;
        try {
            hits = knowledgeCardQueryPort.search(
                    new KnowledgeCardSearchQuery(intent.techStack(), intent.keywords(), SEARCH_LIMIT));
        } catch (RuntimeException ex) {
            log.warn("知识检索失败，返回空结果: techStack={}", intent.techStack(), ex);
            return List.of();
        }
        return hits.stream()
                .map(hit -> new RetrievalHit(
                        hit.id(), hit.title(), hit.symptom(), hit.safeNextStep(), confidence(intent), reason(intent)))
                .toList();
    }

    private String confidence(RetrievalIntent intent) {
        if ((intent.errorCodes() != null && !intent.errorCodes().isEmpty())
                || (intent.objectNames() != null && !intent.objectNames().isEmpty())) {
            return "HIGH";
        }
        if (intent.keywords() != null && !intent.keywords().isBlank()) {
            return "MEDIUM";
        }
        return "LOW";
    }

    private String reason(RetrievalIntent intent) {
        StringBuilder builder = new StringBuilder();
        builder.append("意图技术栈=").append(intent.techStack() == null ? "未指定" : intent.techStack());
        builder.append("; 命中字段=title/symptom");
        if (intent.keywords() != null && !intent.keywords().isBlank()) {
            builder.append("; 关键词=").append(intent.keywords());
        }
        if (intent.errorCodes() != null && !intent.errorCodes().isEmpty()) {
            builder.append("; 错误码=").append(String.join(",", intent.errorCodes()));
        }
        if (intent.objectNames() != null && !intent.objectNames().isEmpty()) {
            builder.append("; 对象=").append(String.join(",", intent.objectNames()));
        }
        return builder.toString();
    }
}
