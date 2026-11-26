package com.cloudlabcopilot.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("知识卡片写入角色准入")
class KnowledgeCardAuthzTest {

    private static final String STUDENT = "it-b5-student";
    private static final String TEACHER = "it-b5-teacher";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String cardBody(String marker) {
        return "{\"techStack\":\"JAVA\",\"title\":\"B5 准入卡片 " + marker + "\","
                + "\"symptom\":\"症状描述\",\"safeNextStep\":\"最小安全下一步\",\"caseOrigin\":\"DERIVED\","
                + "\"sourceType\":\"DEMO_DOC\",\"sourceRef\":\"demo/b5/" + marker + "\","
                + "\"errorPatterns\":[{\"pattern\":\"NullPointer\",\"matchType\":\"KEYWORD\",\"sortNo\":1}],"
                + "\"causes\":[{\"text\":\"引用为空\",\"confidence\":\"HIGH\",\"sortNo\":1}]}";
    }

    private int cardCount() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM knowledge_card", Integer.class);
    }

    @Test
    @DisplayName("学生创建知识卡片被拒绝且卡片数量不变")
    void studentCannotCreateCard() throws Exception {
        int before = cardCount();
        mockMvc.perform(post("/api/v1/knowledge/cards")
                        .header("X-Operator-Id", STUDENT)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cardBody("stu" + System.nanoTime())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_OPERATION"));

        assertThat(cardCount()).isEqualTo(before);
    }

    @Test
    @DisplayName("教师创建知识卡片成功")
    void teacherCanCreateCard() throws Exception {
        mockMvc.perform(post("/api/v1/knowledge/cards")
                        .header("X-Operator-Id", TEACHER)
                        .header("X-Operator-Role", "TEACHER")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(cardBody("tea" + System.nanoTime())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
    }
}
