package com.cloudlabcopilot.common.exception;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.cloudlabcopilot.common.response.ApiResponse;

@DisplayName("数据完整性异常统一映射")
class UnifiedExceptionMappingTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private ApiResponse<Void> map(String cause) {
        return handler.handleDataIntegrity(new DataIntegrityViolationException(cause));
    }

    @Test
    @DisplayName("uk_session_active 映射 ACTIVE_SESSION_EXISTS")
    void mapsActiveSession() {
        ApiResponse<Void> resp = map("duplicate key value violates unique constraint \"uk_session_active\"");
        assertThat(resp.getErrorCode()).isEqualTo("ACTIVE_SESSION_EXISTS");
        assertThat(resp.getCode()).isEqualTo(409);
    }

    @Test
    @DisplayName("lab_code 唯一索引映射 LAB_CODE_CONFLICT")
    void mapsLabCode() {
        ApiResponse<Void> resp = map("duplicate key value violates unique constraint \"lab_definition_lab_code_key\"");
        assertThat(resp.getErrorCode()).isEqualTo("LAB_CODE_CONFLICT");
    }

    @Test
    @DisplayName("uk_knowledge_card_source 映射 RESOURCE_CONFLICT")
    void mapsKnowledgeSourceConflict() {
        ApiResponse<Void> resp = map("duplicate key value violates unique constraint \"uk_knowledge_card_source\"");
        assertThat(resp.getErrorCode()).isEqualTo("RESOURCE_CONFLICT");
        assertThat(resp.getCode()).isEqualTo(409);
    }

    @Test
    @DisplayName("CHECK 约束失败映射 INVALID_PARAMETER")
    void mapsCheckConstraint() {
        ApiResponse<Void> resp = map("new row violates check constraint \"ck_knowledge_tech_stack\"");
        assertThat(resp.getErrorCode()).isEqualTo("INVALID_PARAMETER");
    }

    @Test
    @DisplayName("未识别的唯一冲突映射 RESOURCE_CONFLICT，且不回显原始值")
    void mapsUnknownUniqueConflictWithoutLeakingValues() {
        ApiResponse<Void> resp =
                map("duplicate key value violates unique constraint \"uk_unknown_thing\", key=(k)=(secret-value)");
        assertThat(resp.getErrorCode()).isEqualTo("RESOURCE_CONFLICT");
        assertThat(resp.getMessage()).doesNotContain("secret-value");
    }
}
