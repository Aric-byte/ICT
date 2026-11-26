package com.cloudlabcopilot.knowledge.infrastructure.adapter;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.cloudlabcopilot.knowledge.domain.port.KnowledgeCardQueryPort;
import com.cloudlabcopilot.knowledge.domain.port.KnowledgeSearchCachePort;
import com.cloudlabcopilot.knowledge.infrastructure.converter.KnowledgeCardConverter;
import com.cloudlabcopilot.knowledge.infrastructure.entity.KnowledgeCardCauseEntity;
import com.cloudlabcopilot.knowledge.infrastructure.entity.KnowledgeCardEntity;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardCauseMapper;
import com.cloudlabcopilot.knowledge.infrastructure.mapper.KnowledgeCardMapper;

@Component
public class KnowledgeCardQueryAdapter implements KnowledgeCardQueryPort {

    private final KnowledgeCardMapper cardMapper;
    private final KnowledgeCardCauseMapper causeMapper;
    private final KnowledgeCardConverter converter;
    private final KnowledgeSearchCachePort searchCache;

    public KnowledgeCardQueryAdapter(
            KnowledgeCardMapper cardMapper,
            KnowledgeCardCauseMapper causeMapper,
            KnowledgeCardConverter converter,
            KnowledgeSearchCachePort searchCache) {
        this.cardMapper = cardMapper;
        this.causeMapper = causeMapper;
        this.converter = converter;
        this.searchCache = searchCache;
    }

    @Override
    public Optional<KnowledgeCardSnapshot> findActiveById(Long cardId) {
        if (cardId == null) {
            return Optional.empty();
        }
        KnowledgeCardEntity entity = cardMapper.selectOne(new LambdaQueryWrapper<KnowledgeCardEntity>()
                .eq(KnowledgeCardEntity::getId, cardId)
                .eq(KnowledgeCardEntity::getStatus, "PUBLISHED")
                .eq(KnowledgeCardEntity::getReviewStatus, "APPROVED"));
        return entity == null ? Optional.empty() : Optional.of(toSnapshot(entity));
    }

    @Override
    public List<KnowledgeCardSnapshot> findActiveByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        List<KnowledgeCardEntity> entities = cardMapper.selectList(new LambdaQueryWrapper<KnowledgeCardEntity>()
                .in(KnowledgeCardEntity::getId, ids)
                .eq(KnowledgeCardEntity::getStatus, "PUBLISHED")
                .eq(KnowledgeCardEntity::getReviewStatus, "APPROVED"));
        return entities.stream().map(this::toSnapshot).toList();
    }

    @Override
    public List<KnowledgeCardSearchHit> search(KnowledgeCardSearchQuery query) {
        if (query == null || query.keyword() == null || query.keyword().isBlank()) {
            return List.of();
        }
        Optional<List<KnowledgeCardSearchHit>> cached = searchCache.find(query);
        if (cached.isPresent()) {
            return cached.get();
        }
        List<KnowledgeCardSearchHit> fresh = queryDatabase(query);
        searchCache.put(query, fresh);
        return fresh;
    }

    private List<KnowledgeCardSearchHit> queryDatabase(KnowledgeCardSearchQuery query) {
        String like = "%" + query.keyword() + "%";
        List<KnowledgeCardEntity> entities = cardMapper.search(query.techStack(), query.keyword(), like);
        if (entities == null || entities.isEmpty()) {
            return List.of();
        }

        Map<Long, List<KnowledgeCardCauseView>> causesByCardId = loadCauses(entities);

        int upperBound = query.limit() > 0 ? Math.min(query.limit(), entities.size()) : entities.size();
        return entities.stream()
                .limit(upperBound)
                .map(entity -> new KnowledgeCardSearchHit(
                        entity.getId(),
                        entity.getTechStack(),
                        entity.getTitle(),
                        entity.getSymptom(),
                        entity.getSafeNextStep(),
                        entity.getVerificationMethod(),
                        List.copyOf(causesByCardId.getOrDefault(entity.getId(), List.of()))))
                .toList();
    }

    private Map<Long, List<KnowledgeCardCauseView>> loadCauses(List<KnowledgeCardEntity> entities) {
        List<Long> cardIds = entities.stream()
                .map(KnowledgeCardEntity::getId)
                .filter(id -> id != null)
                .toList();
        if (cardIds.isEmpty()) {
            return Map.of();
        }

        List<KnowledgeCardCauseEntity> causes =
                causeMapper.selectList(new LambdaQueryWrapper<KnowledgeCardCauseEntity>()
                        .in(KnowledgeCardCauseEntity::getCardId, cardIds)
                        .orderByAsc(KnowledgeCardCauseEntity::getSortNo));
        Map<Long, List<KnowledgeCardCauseView>> grouped = new HashMap<>();
        if (causes == null) {
            return grouped;
        }
        for (KnowledgeCardCauseEntity cause : causes) {
            grouped.computeIfAbsent(cause.getCardId(), key -> new ArrayList<>())
                    .add(new KnowledgeCardCauseView(
                            cause.getCauseText(),
                            cause.getConfidence(),
                            cause.getSortNo() == null ? 1 : cause.getSortNo()));
        }
        grouped.values().forEach(group -> group.sort(Comparator.comparingInt(KnowledgeCardCauseView::sortNo)));
        return grouped;
    }

    private KnowledgeCardSnapshot toSnapshot(KnowledgeCardEntity entity) {
        return new KnowledgeCardSnapshot(
                entity.getId(),
                entity.getTechStack(),
                entity.getTitle(),
                entity.getStatus(),
                entity.getReviewStatus(),
                converter.toDomain(entity, null, null).getApplicableVersions(),
                entity.getSourceType(),
                entity.getSourceRef());
    }
}
