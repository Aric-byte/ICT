package com.cloudlabcopilot.retrieval.domain.model;

/**
 * 可解释检索命中结果。
 *
 * <p>confidence 取值 HIGH/MEDIUM/LOW；reason 说明意图类别、命中字段与关键词，供诊断回答引用。
 */
public record RetrievalHit(
        Long cardId, String title, String symptom, String safeNextStep, String confidence, String reason) {}
