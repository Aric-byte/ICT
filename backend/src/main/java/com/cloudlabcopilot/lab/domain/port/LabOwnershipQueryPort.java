package com.cloudlabcopilot.lab.domain.port;

/**
 * 实验归属查询能力。
 *
 * <p>用于教师/作者范围收敛：仅能访问自己拥有的实验相关数据（K-9 默认口径）。
 */
public interface LabOwnershipQueryPort {

    boolean existsOwnedLab(String operatorId, Long labId);
}
