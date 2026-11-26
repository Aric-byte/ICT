package com.cloudlabcopilot.diagnosis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("问答导出安全与准入")
class RetentionExportSecurityTest {

    private static final String TEACHER = "it-export-teacher";
    private static final String STUDENT = "it-export-student";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM diagnosis_question WHERE operator_id IN (?, ?)", TEACHER, STUDENT);
    }

    private void askAsTeacher(String question) throws Exception {
        mockMvc.perform(post("/api/v1/diagnosis/questions")
                        .header("X-Operator-Id", TEACHER)
                        .header("X-Operator-Role", "TEACHER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + question + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    private MvcResult export(String operator, String role, int limit) throws Exception {
        return mockMvc.perform(get("/api/v1/diagnosis/history/export")
                        .param("limit", String.valueOf(limit))
                        .header("X-Operator-Id", operator)
                        .header("X-Operator-Role", role))
                .andReturn();
    }

    @Test
    @DisplayName("CSV 公式前缀被前置单引号转义")
    void formulaPrefixEscaped() throws Exception {
        askAsTeacher("=SUM(A1)");
        askAsTeacher("+1");
        askAsTeacher("-1");
        askAsTeacher("@cmd");

        MvcResult result = export(TEACHER, "TEACHER", 1000);
        String csv = result.getResponse().getContentAsString();
        assertThat(csv).contains("'=SUM(A1)").contains("'+1").contains("'-1").contains("'@cmd");
    }

    @Test
    @DisplayName("超过上限时标记截断")
    void truncatedFlagSet() throws Exception {
        askAsTeacher("relation does not exist");
        askAsTeacher("connection refused");

        MvcResult result = export(TEACHER, "TEACHER", 1);
        assertThat(result.getResponse().getHeader("X-Export-Truncated")).isEqualTo("true");
        assertThat(result.getResponse().getHeader("X-Export-Count")).isEqualTo("2");
    }

    @Test
    @DisplayName("学生无导出权限")
    void studentForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/diagnosis/history/export")
                        .header("X-Operator-Id", STUDENT)
                        .header("X-Operator-Role", "STUDENT"))
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_OPERATION"));
    }

    @Test
    @DisplayName("历史文本中的凭据被脱敏")
    void sensitiveTextRedacted() throws Exception {
        jdbcTemplate.update(
                "INSERT INTO diagnosis_question (question_id, follow_up_index, operator_id, tech_stack,"
                        + " question_text, retention_expire_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                "Q-EXPORT-SECRET",
                0,
                TEACHER,
                "JAVA",
                "连接参数 password=abc123456",
                OffsetDateTime.now().plusDays(90),
                OffsetDateTime.now());

        MvcResult result = export(TEACHER, "TEACHER", 1000);
        assertThat(result.getResponse().getContentAsString()).contains("[REDACTED]");
    }
}
