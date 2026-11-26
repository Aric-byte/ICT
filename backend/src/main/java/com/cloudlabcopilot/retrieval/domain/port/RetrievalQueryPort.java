package com.cloudlabcopilot.retrieval.domain.port;

import java.util.List;

import com.cloudlabcopilot.retrieval.domain.model.RetrievalHit;

/**
 * 知识检索能力。
 *
 * <p>跨模块只依赖本 Port；具体实现位于 retrieval/application，知识数据经 knowledge 的 domain port 获取。
 */
public interface RetrievalQueryPort {

    List<RetrievalHit> retrieve(String question, String techStack);
}
