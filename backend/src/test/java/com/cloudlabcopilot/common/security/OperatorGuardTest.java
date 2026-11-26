package com.cloudlabcopilot.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.cloudlabcopilot.common.exception.BusinessException;
import com.cloudlabcopilot.common.response.ErrorCode;

@DisplayName("角色准入守卫")
class OperatorGuardTest {

    @Test
    @DisplayName("学生角色被拒绝")
    void rejectsStudent() {
        OperatorPrincipal student = new OperatorPrincipal("s-1", OperatorPrincipal.Role.STUDENT);
        assertThatThrownBy(() -> OperatorGuard.requireAnyOf(
                        student, OperatorPrincipal.Role.AUTHOR, OperatorPrincipal.Role.TEACHER))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex ->
                        assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(ErrorCode.FORBIDDEN_OPERATION));
    }

    @Test
    @DisplayName("教师与作者角色放行")
    void allowsTeacherAndAuthor() {
        assertThatCode(() -> OperatorGuard.requireAnyOf(
                        new OperatorPrincipal("t-1", OperatorPrincipal.Role.TEACHER),
                        OperatorPrincipal.Role.AUTHOR,
                        OperatorPrincipal.Role.TEACHER))
                .doesNotThrowAnyException();
        assertThatCode(() -> OperatorGuard.requireAnyOf(
                        new OperatorPrincipal("a-1", OperatorPrincipal.Role.AUTHOR),
                        OperatorPrincipal.Role.AUTHOR,
                        OperatorPrincipal.Role.TEACHER))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("INTERNAL 仅按调用方白名单放行")
    void allowsInternalOnlyWhenListed() {
        OperatorPrincipal internal = new OperatorPrincipal("i-1", OperatorPrincipal.Role.INTERNAL);
        assertThatThrownBy(() -> OperatorGuard.requireAnyOf(internal, OperatorPrincipal.Role.AUTHOR))
                .isInstanceOf(BusinessException.class);
        assertThatCode(() -> OperatorGuard.requireAnyOf(
                        internal, OperatorPrincipal.Role.AUTHOR, OperatorPrincipal.Role.INTERNAL))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("身份缺失不静默放行")
    void rejectsMissingIdentity() {
        assertThatThrownBy(() -> OperatorGuard.requireAnyOf(null, OperatorPrincipal.Role.AUTHOR))
                .isInstanceOf(BusinessException.class)
                .satisfies(ex -> assertThat(((BusinessException) ex).getErrorCode())
                        .isEqualTo(ErrorCode.OPERATOR_IDENTITY_REQUIRED));
    }
}
