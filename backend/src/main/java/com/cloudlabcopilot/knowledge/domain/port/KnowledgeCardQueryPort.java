package com.cloudlabcopilot.knowledge.domain.port;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface KnowledgeCardQueryPort {

    Optional<KnowledgeCardSnapshot> findActiveById(Long cardId);

    List<KnowledgeCardSnapshot> findActiveByIds(Collection<Long> ids);

    List<KnowledgeCardSearchHit> search(KnowledgeCardSearchQuery query);

    record KnowledgeCardSearchQuery(String techStack, String keyword, int limit) {}

    record KnowledgeCardSearchHit(
            Long id,
            String techStack,
            String title,
            String symptom,
            String safeNextStep,
            String verificationMethod,
            List<KnowledgeCardCauseView> causes) {}

    record KnowledgeCardCauseView(String causeText, String confidence, int sortNo) {}

    record KnowledgeCardSnapshot(
            Long id,
            String techStack,
            String title,
            String status,
            String reviewStatus,
            List<String> applicableVersions,
            String sourceType,
            String sourceRef) {}
}
