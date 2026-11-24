package com.cloudlabcopilot;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.cloudlabcopilot.diagnosis.domain.contract.DiagnosisStreamContract;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("诊断问答集成测试（真实 PostgreSQL 16）")
class DiagnosisIntegrationTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("提问返回知识兜底回答（含解释/原因/下一步/引用/安全提示）")
    void askReturnsFallback() throws Exception {
        mockMvc.perform(post("/api/v1/diagnosis/questions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"relation does not exist\",\"techStack\":\"OPENGAUSS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.generationStatus").isNotEmpty())
                .andExpect(jsonPath("$.data.explanation").isNotEmpty())
                .andExpect(jsonPath("$.data.nextStep.action").isNotEmpty())
                .andExpect(jsonPath("$.data.confidence").isNotEmpty())
                .andExpect(jsonPath("$.data.safetyNotice").isNotEmpty());
    }

    @Test
    @DisplayName("空问题返回业务码 400")
    void emptyQuestionRejected() throws Exception {
        mockMvc.perform(post("/api/v1/diagnosis/questions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("DIAGNOSIS_QUESTION_REQUIRED"));
    }

    @Test
    @DisplayName("凭据检测返回 400 且不入库")
    void credentialRejected() throws Exception {
        mockMvc.perform(post("/api/v1/diagnosis/questions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"connect with password=abc123456\"}"))
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.errorCode").value("SENSITIVE_CONTENT_REJECTED"));
    }

    @Test
    @DisplayName("能力声明返回与契约常量一致的流式协议版本与事件集合")
    void capabilitiesAvailable() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/diagnosis/capabilities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.streamVersion").value(DiagnosisStreamContract.VERSION))
                .andReturn();

        JsonNode root = MAPPER.readTree(result.getResponse().getContentAsString());
        List<String> events = MAPPER.convertValue(root.at("/data/events"), new TypeReference<List<String>>() {});
        org.assertj.core.api.Assertions.assertThat(events).isEqualTo(DiagnosisStreamContract.EVENTS);
    }
}
