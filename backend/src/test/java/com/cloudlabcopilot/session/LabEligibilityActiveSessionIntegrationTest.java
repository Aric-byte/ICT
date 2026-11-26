package com.cloudlabcopilot.session;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("资格预检活跃会话（真实 Port）")
class LabEligibilityActiveSessionIntegrationTest {

    private static final String OWNER = "it-b4-owner-elig";
    private static final String STUDENT = "it-b4-student-elig";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    private SessionFixture fixture;

    @BeforeEach
    void setUp() {
        fixture = new SessionFixture(mockMvc, mapper);
    }

    private JsonNode eligibility(String labCode) throws Exception {
        return fixture.getJson("/api/v1/labs/" + labCode + "/start-eligibility", STUDENT, "STUDENT")
                .path("data");
    }

    @Test
    @DisplayName("无活跃会话时 activeSessionId 为空")
    void noActiveSession() throws Exception {
        String labCode = fixture.createPublishedLab(OWNER, 2);
        assertThat(eligibility(labCode).path("activeSessionId").asText("")).isEmpty();
    }

    @Test
    @DisplayName("已有活跃会话时回填 sessionId")
    void activeSessionReturned() throws Exception {
        String labCode = fixture.createPublishedLab(OWNER, 2);
        String sessionId = fixture.startSession(labCode, STUDENT, "STUDENT");
        assertThat(eligibility(labCode).path("activeSessionId").asText()).isEqualTo(sessionId);
    }
}
