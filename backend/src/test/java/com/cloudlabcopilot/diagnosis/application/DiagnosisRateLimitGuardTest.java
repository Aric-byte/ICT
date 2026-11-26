package com.cloudlabcopilot.diagnosis.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisRateLimitPort;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisRateLimitPort.RateLimitResult;

@DisplayName("诊断限流错误码映射")
class DiagnosisRateLimitGuardTest {

    @Test
    @DisplayName("限流触发时抛出 429 业务错误码")
    void throwsRateLimitedBusinessException() {
        DiagnosisRateLimitPort port = mock(DiagnosisRateLimitPort.class);
        when(port.tryAcquire("student-9")).thenReturn(new RateLimitResult(false, 0, 42));
        DiagnosisRateLimitGuard guard = new DiagnosisRateLimitGuard(port);

        BusinessException exception = assertThrows(BusinessException.class, () -> guard.checkOrThrow("student-9"));

        assertThat(exception.getCode()).isEqualTo(429);
        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.DIAGNOSIS_RATE_LIMITED);
    }

    @Test
    @DisplayName("未触发限流时正常放行")
    void allowsUnderLimit() {
        DiagnosisRateLimitPort port = mock(DiagnosisRateLimitPort.class);
        when(port.tryAcquire("student-9")).thenReturn(new RateLimitResult(true, 9, 0));

        assertDoesNotThrow(() -> new DiagnosisRateLimitGuard(port).checkOrThrow("student-9"));
    }
}
