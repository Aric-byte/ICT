package com.cloudlabcopilot.session;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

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

import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("会话快照落库与状态一致性")
class SessionSnapshotAndConcurrencyTest {

    private static final String OWNER = "it-b4-owner-snap";
    private static final String STUDENT = "it-b4-student-snap";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper mapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private SessionFixture fixture;

    @BeforeEach
    void setUp() {
        fixture = new SessionFixture(mockMvc, mapper);
    }

    private int count(String table, String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + table + " WHERE session_id = ?", Integer.class, sessionId);
    }

    private void advance(String sessionId, int expectStepNo) throws Exception {
        mockMvc.perform(post("/api/v1/sessions/" + sessionId + "/advance")
                        .header("X-Operator-Id", STUDENT)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"expectStepNo\":" + expectStepNo + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    private void postAction(String sessionId, String action, String body) throws Exception {
        var request = post("/api/v1/sessions/" + sessionId + "/" + action)
                .header("X-Operator-Id", STUDENT)
                .header("X-Operator-Role", "STUDENT");
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        mockMvc.perform(request)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }

    @Test
    @DisplayName("推进/暂停/恢复/回退/放弃五动作各写 1 条记录与 1 条快照")
    void fiveActionsWriteFiveRecordsAndSnapshots() throws Exception {
        String labCode = fixture.createPublishedLab(OWNER, 3);
        String sessionId = fixture.startSession(labCode, STUDENT, "STUDENT");
        int recordsBefore = count("lab_execution_record", sessionId);
        int snapshotsBefore = count("lab_session_state_snapshot", sessionId);

        advance(sessionId, 1);
        postAction(sessionId, "pause", "{\"pauseReason\":\"测试暂停\"}");
        postAction(sessionId, "resume", null);
        postAction(sessionId, "rollback", "{\"expectStepNo\":2}");
        postAction(sessionId, "abandon", "{\"reason\":\"测试放弃原因满足最小长度\"}");

        assertThat(count("lab_execution_record", sessionId)).isEqualTo(recordsBefore + 5);
        assertThat(count("lab_session_state_snapshot", sessionId)).isEqualTo(snapshotsBefore + 5);
    }

    @Test
    @DisplayName("快照关键字段完整非空")
    void snapshotFieldsArePopulated() throws Exception {
        String labCode = fixture.createPublishedLab(OWNER, 3);
        String sessionId = fixture.startSession(labCode, STUDENT, "STUDENT");
        advance(sessionId, 1);

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT * FROM lab_session_state_snapshot WHERE session_id = ? ORDER BY id DESC LIMIT 1", sessionId);
        assertThat(row.get("status_before")).isNotNull();
        assertThat(row.get("status_after")).isNotNull();
        assertThat(row.get("step_before")).isNotNull();
        assertThat(row.get("step_after")).isNotNull();
        assertThat(row.get("blocked_after")).isNotNull();
        assertThat(row.get("state_label")).isNotNull();
        assertThat(row.get("trigger_event")).isNotNull();
        assertThat(row.get("operator_id")).isNotNull();
        assertThat(row.get("computed_at")).isNotNull();
    }

    @Test
    @DisplayName("阻塞后放弃会清空阻塞标记与阻塞原因")
    void abandonClearsBlockedState() throws Exception {
        String labCode = fixture.createPublishedLab(OWNER, 3);
        String sessionId = fixture.startSession(labCode, STUDENT, "STUDENT");
        postAction(sessionId, "block", "{\"category\":\"ENVIRONMENT\"}");
        postAction(sessionId, "abandon", "{\"reason\":\"测试放弃原因满足最小长度\"}");

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT status, blocked_flag, block_reason_category FROM lab_session WHERE session_id = ?", sessionId);
        assertThat(row.get("status")).isEqualTo("ABANDONED");
        assertThat(row.get("blocked_flag")).isEqualTo(Boolean.FALSE);
        assertThat(row.get("block_reason_category")).isNull();
    }

    @Test
    @DisplayName("末步完成后写入 SESSION_COMPLETED 快照")
    void finalStepWritesCompletedSnapshot() throws Exception {
        String labCode = fixture.createPublishedLab(OWNER, 3);
        String sessionId = fixture.startSession(labCode, STUDENT, "STUDENT");
        advance(sessionId, 1);
        advance(sessionId, 2);
        advance(sessionId, 3);

        Map<String, Object> row =
                jdbcTemplate.queryForMap("SELECT status FROM lab_session WHERE session_id = ?", sessionId);
        assertThat(row.get("status")).isEqualTo("COMPLETED");
        Integer completedSnapshots = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM lab_session_state_snapshot WHERE session_id = ? AND trigger_event = 'SESSION_COMPLETED'",
                Integer.class,
                sessionId);
        assertThat(completedSnapshots).isEqualTo(1);
    }
}
