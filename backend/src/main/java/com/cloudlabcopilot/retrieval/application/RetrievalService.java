package com.cloudlabcopilot.retrieval.application;

import java.util.List;

import org.springframework.stereotype.Service;

import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchHit;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort.KnowledgeCardSearchQuery;
import com.cloudlabcopilot.retrieval.domain.RetrievalIntentExtractor;
import com.cloudlabcopilot.retrieval.domain.model.RetrievalIntent;

@Service
public class RetrievalService {

    private static final int SEARCH_LIMIT = 6;

    private final KnowledgeCardQueryPort knowledgeCardQueryPort;
    private final RetrievalIntentExtractor extractor;

    public RetrievalService(KnowledgeCardQueryPort knowledgeCardQueryPort, RetrievalIntentExtractor extractor) {
        this.knowledgeCardQueryPort = knowledgeCardQueryPort;
        this.extractor = extractor;
    }

    public List<KnowledgeCardSearchHit> retrieve(String question, String techStack) {
        RetrievalIntent intent = extractor.extract(question, techStack);
        return knowledgeCardQueryPort.search(
                new KnowledgeCardSearchQuery(intent.techStack(), intent.keywords(), SEARCH_LIMIT));
    }
}
