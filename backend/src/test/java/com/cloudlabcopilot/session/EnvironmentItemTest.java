package com.cloudlabcopilot.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("会话环境登记敏感校验与主键查询")
class EnvironmentItemTest {

    private static final String OWNER = "it-b4-owner-env";
    private static final String STUDENT = "it-b4-student-env";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    private SessionFixture fixture;

    @BeforeEach
    void setUp() {
        fixture = new SessionFixture(mockMvc, mapper);
    }

    private String newSession() throws Exception {
        String labCode = fixture.createPublishedLab(OWNER, 2);
        return fixture.startSession(labCode, STUDENT, "STUDENT");
    }

    private void register(String sessionId, String key, String value) throws Exception {
        mockMvc.perform(put("/api/v1/sessions/" + sessionId + "/environment-items/" + key)
                .header("X-Operator-Id", STUDENT)
                .header("X-Operator-Role", "STUDENT")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"value\":\"" + value + "\"}"));
    }

    @Test
    @DisplayName("敏感环境键被拒绝且不落库")
    void sensitiveKeyRejected() throws Exception {
        String sessionId = newSession();
        mockMvc.perform(put("/api/v1/sessions/" + sessionId + "/environment-items/DB_PASSWORD")
                        .header("X-Operator-Id", STUDENT)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"x\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("ENV_KEY_SENSITIVE"));

        var items = fixture.getJson("/api/v1/sessions/" + sessionId + "/environment-items", STUDENT, "STUDENT");
        assertThat(items.path("data")).isEmpty();
    }

    @Test
    @DisplayName("敏感环境值被拒绝")
    void sensitiveValueRejected() throws Exception {
        String sessionId = newSession();
        mockMvc.perform(put("/api/v1/sessions/" + sessionId + "/environment-items/JAVA_HOME")
                        .header("X-Operator-Id", STUDENT)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"password=secret123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("SENSITIVE_CONTENT_REJECTED"));
    }

    @Test
    @DisplayName("正常环境键可登记并通过 selectByKey 查询")
    void normalKeyRegistered() throws Exception {
        String sessionId = newSession();
        mockMvc.perform(put("/api/v1/sessions/" + sessionId + "/environment-items/JAVA_HOME")
                        .header("X-Operator-Id", STUDENT)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"/usr/lib/jvm\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        var items = fixture.getJson("/api/v1/sessions/" + sessionId + "/environment-items", STUDENT, "STUDENT");
        assertThat(items.path("data")).hasSize(1);
        assertThat(items.path("data").get(0).path("key").asText()).isEqualTo("JAVA_HOME");
    }

    @Test
    @DisplayName("超长环境值被拒绝")
    void oversizedValueRejected() throws Exception {
        String sessionId = newSession();
        String longValue = "a".repeat(513);
        mockMvc.perform(put("/api/v1/sessions/" + sessionId + "/environment-items/TEST_LONG")
                        .header("X-Operator-Id", STUDENT)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + longValue + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(400));
    }
}
