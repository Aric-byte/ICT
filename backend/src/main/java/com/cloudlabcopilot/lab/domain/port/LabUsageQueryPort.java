package com.cloudlabcopilot.lab.domain.port;

public interface LabUsageQueryPort {

    long countSessionsByLab(Long labId);

    long countActiveSessionsByVersion(Long labId, int versionNo);

    /**
     * 查询操作者在指定实验下的活跃会话标识。
     *
     * <p>默认返回 null 以保证接口可增量演进；具体实现由 session 模块的 Adapter 覆盖。
     */
    default String findActiveSessionId(Long labId, String operatorId) {
        return null;
    }
}
