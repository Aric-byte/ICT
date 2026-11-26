package com.cloudlabcopilot.common.security;

import java.util.Arrays;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;

/**
 * 角色准入守卫。
 *
 * <p>约束来源：AGENTS.md 第一章第 7 条与缺陷台账 D-06.3。写操作入口统一调用，读操作不限制。
 */
public final class OperatorGuard {

    private OperatorGuard() {}

    /**
     * 要求操作者角色属于允许集合。
     *
     * @param operator 已解析的操作者身份，缺失时视为身份校验失败
     * @param allowed 允许的角色集合
     */
    public static void requireAnyOf(OperatorPrincipal operator, OperatorPrincipal.Role... allowed) {
        if (operator == null || operator.role() == null) {
            throw new BusinessException(ErrorCode.OPERATOR_IDENTITY_REQUIRED);
        }
        boolean permitted = Arrays.stream(allowed).anyMatch(role -> role == operator.role());
        if (!permitted) {
            throw new BusinessException(ErrorCode.FORBIDDEN_OPERATION);
        }
    }
}
