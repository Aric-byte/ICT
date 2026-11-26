package com.cloudlabcopilot.session;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

final class SessionFixture {

    private final MockMvc mockMvc;
    private final ObjectMapper mapper;

    SessionFixture(MockMvc mockMvc, ObjectMapper mapper) {
        this.mockMvc = mockMvc;
        this.mapper = mapper;
    }

    String createPublishedLab(String owner, int stepCount) throws Exception {
        String labCode = "T-B4-" + System.nanoTime();
        String create = "{\"labCode\":\"" + labCode
                + "\",\"name\":\"B4 实验\",\"techStack\":\"MYSQL\",\"difficulty\":\"BEGINNER\",\"objective\":\"目标\"}";
        mockMvc.perform(post("/api/v1/labs")
                        .header("X-Operator-Id", owner)
                        .header("X-Operator-Role", "AUTHOR")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(create))
                .andExpect(status().isOk());
        StringBuilder steps = new StringBuilder("{\"steps\":[");
        for (int i = 1; i <= stepCount; i++) {
            if (i > 1) {
                steps.append(',');
            }
            steps.append("{\"stepNo\":")
                    .append(i)
                    .append(",\"title\":\"步骤")
                    .append(i)
                    .append("\",\"instruction\":\"执行\",\"completionCriteria\":\"完成\"}");
        }
        steps.append("]}");
        mockMvc.perform(put("/api/v1/labs/" + labCode + "/steps")
                        .header("X-Operator-Id", owner)
                        .header("X-Operator-Role", "AUTHOR")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(steps.toString()))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/labs/" + labCode + "/preconditions")
                        .header("X-Operator-Id", owner)
                        .header("X-Operator-Role", "AUTHOR")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"preconditions\":[{\"sortNo\":1,\"type\":\"ENV\",\"level\":\"REQUIRED\","
                                + "\"description\":\"已安装 MySQL\"}]}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/labs/" + labCode + "/publish")
                        .header("X-Operator-Id", owner)
                        .header("X-Operator-Role", "AUTHOR"))
                .andExpect(status().isOk());
        return labCode;
    }

    long labId(String labCode, String operator, String role) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/labs/" + labCode)
                        .header("X-Operator-Id", operator)
                        .header("X-Operator-Role", role))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("labId")
                .asLong();
    }

    String startSession(String labCode, String operator, String role) throws Exception {
        return startSessionByLabId(labId(labCode, operator, role), operator, role);
    }

    String startSessionByLabId(long labId, String operator, String role) throws Exception {
        String body = "{\"labId\":" + labId + ",\"versionNo\":1,\"preconditionConfirmed\":true}";
        MvcResult result = mockMvc.perform(post("/api/v1/sessions")
                        .header("X-Operator-Id", operator)
                        .header("X-Operator-Role", role)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString())
                .path("data")
                .path("sessionId")
                .asText();
    }

    JsonNode getJson(String url, String operator, String role) throws Exception {
        MvcResult result = mockMvc.perform(
                        get(url).header("X-Operator-Id", operator).header("X-Operator-Role", role))
                .andExpect(status().isOk())
                .andReturn();
        return mapper.readTree(result.getResponse().getContentAsString());
    }
}
