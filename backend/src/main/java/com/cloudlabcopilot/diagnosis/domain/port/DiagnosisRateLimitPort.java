package com.cloudlabcopilot.diagnosis.domain.port;

/**
 * 诊断接口限流能力端口。
 *
 * <p>业务只关心"某个操作者在当前窗口是否还能继续提问"，具体使用 Redis 还是进程内计数器由基础设施层实现。
 */
public interface DiagnosisRateLimitPort {

    RateLimitResult tryAcquire(String operatorId);

    /**
     * @param allowed 本次是否放行
     * @param remaining 当前窗口剩余可用次数
     * @param retryAfterSeconds 被拒绝时建议的重试等待秒数
     */
    record RateLimitResult(boolean allowed, long remaining, long retryAfterSeconds) {}
}
