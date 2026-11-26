package com.cloudlabcopilot.diagnosis.application;

import java.util.Map;

import org.springframework.stereotype.Service;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisRateLimitPort;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisRateLimitPort.RateLimitResult;

/**
 * 诊断接口限流守卫：把"是否放行"的判定统一收口到业务错误码 {@link ErrorCode#DIAGNOSIS_RATE_LIMITED}。
 */
@Service
public class DiagnosisRateLimitGuard {

    private final DiagnosisRateLimitPort rateLimitPort;

    public DiagnosisRateLimitGuard(DiagnosisRateLimitPort rateLimitPort) {
        this.rateLimitPort = rateLimitPort;
    }

    public RateLimitResult tryAcquire(String operatorId) {
        return rateLimitPort.tryAcquire(operatorId);
    }

    public void checkOrThrow(String operatorId) {
        RateLimitResult result = rateLimitPort.tryAcquire(operatorId);
        if (!result.allowed()) {
            throw new BusinessException(
                    ErrorCode.DIAGNOSIS_RATE_LIMITED, Map.of("retryAfterSeconds", result.retryAfterSeconds()));
        }
    }
}
