package com.cloudlabcopilot.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("N-02 会话状态感知诊断集成测试（真实 PostgreSQL 16）")
class DiagnosisSessionContextIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    private SessionFixture fixture;

    @BeforeEach
    void setUp() {
        fixture = new SessionFixture(mockMvc, MAPPER);
    }

    @Test
    @DisplayName("携带本人 sessionId 返回 FULL 且含 CONTEXT_FACT 引用")
    void fullContextWithCitations() throws Exception {
        String owner = "it-n02-owner-" + System.nanoTime();
        String student = "it-n02-student-" + System.nanoTime();
        String labCode = fixture.createPublishedLab(owner, 3);
        String sessionId = fixture.startSession(labCode, student, "STUDENT");

        JsonNode data = askDiagnosis(student, sessionId, labCode);

        assertThat(data.path("contextCompleteness").asText()).isEqualTo("FULL");
        assertThat(data.path("sessionContext").path("experimentName").asText()).isNotBlank();
        boolean hasContextFact = false;
        for (JsonNode citation : data.path("citations")) {
            if ("CONTEXT_FACT".equals(citation.path("sourceType").asText())) {
                hasContextFact = true;
                break;
            }
        }
        assertThat(hasContextFact).isTrue();
    }

    @Test
    @DisplayName("越权 sessionId 降级为 NONE + SESSION_CONTEXT_UNAVAILABLE 且 HTTP 200")
    void unauthorizedSessionDegradesGracefully() throws Exception {
        String owner = "it-n02-owner2-" + System.nanoTime();
        String student = "it-n02-student2-" + System.nanoTime();
        String intruder = "it-n02-intruder-" + System.nanoTime();
        String labCode = fixture.createPublishedLab(owner, 2);
        String sessionId = fixture.startSession(labCode, student, "STUDENT");

        JsonNode data = askDiagnosis(intruder, sessionId, labCode);

        assertThat(data.path("contextCompleteness").asText()).isEqualTo("NONE");
        assertThat(data.path("sessionContext").path("unavailableReason").asText())
                .isEqualTo("SESSION_CONTEXT_UNAVAILABLE");
    }

    @Test
    @DisplayName("上下文查询为只读：诊断前后会话状态与进度不变")
    void readOnlyContextQuery() throws Exception {
        String owner = "it-n02-owner3-" + System.nanoTime();
        String student = "it-n02-student3-" + System.nanoTime();
        String labCode = fixture.createPublishedLab(owner, 4);
        String sessionId = fixture.startSession(labCode, student, "STUDENT");

        JsonNode before = fixture.getJson("/api/v1/sessions/" + sessionId, student, "STUDENT");
        askDiagnosis(student, sessionId, labCode);
        JsonNode after = fixture.getJson("/api/v1/sessions/" + sessionId, student, "STUDENT");

        assertThat(after.path("data").path("status").asText())
                .isEqualTo(before.path("data").path("status").asText());
        assertThat(after.path("data").path("currentStepNo").asInt())
                .isEqualTo(before.path("data").path("currentStepNo").asInt());
    }

    private JsonNode askDiagnosis(String operator, String sessionId, String labCode) throws Exception {
        String body = "{\"question\":\"relation does not exist\",\"techStack\":\"OPENGAUSS\",\"sessionId\":\""
                + sessionId + "\",\"labCode\":\"" + labCode + "\"}";
        MvcResult result = mockMvc.perform(post("/api/v1/diagnosis/questions")
                        .header("X-Operator-Id", operator)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = MAPPER.readTree(result.getResponse().getContentAsString());
        assertThat(root.path("code").asInt()).isEqualTo(200);
        return root.path("data");
    }
}