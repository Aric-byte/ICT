package com.cloudlabcopilot.session;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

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
@DisplayName("会话列表角色与归属范围")
class SessionListScopeTest {

    private static final String TEACHER_A = "it-b4-teacher-a";
    private static final String TEACHER_B = "it-b4-teacher-b";
    private static final String STUDENT_A = "it-b4-student-a";
    private static final String STUDENT_B = "it-b4-student-b";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    private SessionFixture fixture;

    @BeforeEach
    void setUp() {
        fixture = new SessionFixture(mockMvc, mapper);
    }

    private Set<String> sessionIds(String operator, String role) throws Exception {
        JsonNode root = fixture.getJson("/api/v1/sessions", operator, role);
        Set<String> ids = new HashSet<>();
        root.path("data").forEach(node -> ids.add(node.path("sessionId").asText()));
        return ids;
    }

    private record Scenario(String sessionA, String sessionB) {}

    private Scenario prepareTwoOwners() throws Exception {
        String labA = fixture.createPublishedLab(TEACHER_A, 2);
        String labB = fixture.createPublishedLab(TEACHER_B, 2);
        String sessionA = fixture.startSession(labA, STUDENT_A, "STUDENT");
        String sessionB = fixture.startSession(labB, STUDENT_B, "STUDENT");
        return new Scenario(sessionA, sessionB);
    }

    @Test
    @DisplayName("学生仅能看到自己的会话")
    void studentSeesOwnSessionsOnly() throws Exception {
        Scenario scenario = prepareTwoOwners();
        Set<String> ids = sessionIds(STUDENT_A, "STUDENT");
        assertThat(ids).contains(scenario.sessionA());
        assertThat(ids).doesNotContain(scenario.sessionB());
    }

    @Test
    @DisplayName("教师仅能看到自有实验下的会话")
    void teacherSeesOwnLabSessionsOnly() throws Exception {
        Scenario scenario = prepareTwoOwners();
        Set<String> ids = sessionIds(TEACHER_A, "AUTHOR");
        assertThat(ids).contains(scenario.sessionA());
        assertThat(ids).doesNotContain(scenario.sessionB());
    }

    @Test
    @DisplayName("伪造教师角色仍按归属范围 fail-closed")
    void forgedTeacherRoleStaysFailClosed() throws Exception {
        Scenario scenario = prepareTwoOwners();
        Set<String> ids = sessionIds(STUDENT_A, "TEACHER");
        assertThat(ids).doesNotContain(scenario.sessionA());
        assertThat(ids).doesNotContain(scenario.sessionB());
    }
}
