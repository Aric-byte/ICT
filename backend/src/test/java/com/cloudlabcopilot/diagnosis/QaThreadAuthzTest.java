package com.cloudlabcopilot.diagnosis;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("问答线程归属校验")
class QaThreadAuthzTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    private String createThread(String operator) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/diagnosis/threads")
                        .header("X-Operator-Id", operator)
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"归属测试\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return MAPPER.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("threadId")
                .asText();
    }

    @Test
    @DisplayName("他人线程读取返回与不存在一致的 404")
    void otherOperatorThreadHidden() throws Exception {
        String threadId = createThread("it-qa-owner");
        mockMvc.perform(get("/api/v1/diagnosis/threads/" + threadId)
                        .header("X-Operator-Id", "it-qa-other")
                        .header("X-Operator-Role", "STUDENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.errorCode").value("DIAGNOSIS_THREAD_NOT_FOUND"));
    }

    @Test
    @DisplayName("不存在线程返回 404")
    void missingThreadReturns404() throws Exception {
        mockMvc.perform(get("/api/v1/diagnosis/threads/not-exist-thread")
                        .header("X-Operator-Id", "it-qa-any")
                        .header("X-Operator-Role", "STUDENT"))
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.errorCode").value("DIAGNOSIS_THREAD_NOT_FOUND"));
    }

    @Test
    @DisplayName("教师非归属读取同样不可见")
    void teacherNotOwnerHidden() throws Exception {
        String threadId = createThread("it-qa-student-owner");
        mockMvc.perform(get("/api/v1/diagnosis/threads/" + threadId)
                        .header("X-Operator-Id", "it-qa-teacher")
                        .header("X-Operator-Role", "TEACHER"))
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.errorCode").value("DIAGNOSIS_THREAD_NOT_FOUND"));
    }
}
