package com.cloudlabcopilot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.cloudlabcopilot.diagnosis.domain.contract.DiagnosisStreamContract;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("诊断 SSE 流式契约测试")
class DiagnosisStreamContractTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("事件序列完整、seq 严格递增且版本与能力声明同源")
    void streamEventSequence() throws Exception {
        String body = stream("relation does not exist", "OPENGAUSS");
        List<Map<String, Object>> frames = parseFrames(body);
        List<String> names =
                frames.stream().map(frame -> String.valueOf(frame.get("event"))).toList();

        assertThat(names).hasSizeGreaterThanOrEqualTo(9);
        assertThat(names.get(0)).isEqualTo(DiagnosisStreamContract.EVENT_STREAM_VERSION);
        assertThat(names.get(1)).isEqualTo(DiagnosisStreamContract.EVENT_CONTEXT);
        assertThat(names.get(2)).isEqualTo(DiagnosisStreamContract.EVENT_RESTATE);
        assertThat(names)
                .contains(
                        DiagnosisStreamContract.EVENT_CAUSES,
                        DiagnosisStreamContract.EVENT_CITATIONS,
                        DiagnosisStreamContract.EVENT_NEXT_STEP,
                        DiagnosisStreamContract.EVENT_DEGRADED);
        assertThat(names).doesNotContain(DiagnosisStreamContract.EVENT_ERROR);
        assertThat(names.get(names.size() - 1)).isEqualTo(DiagnosisStreamContract.EVENT_FINAL);
        assertThat(names.stream()
                        .filter(DiagnosisStreamContract.EVENT_CHUNK::equals)
                        .count())
                .isGreaterThanOrEqualTo(1L);

        int expectedSeq = DiagnosisStreamContract.FIRST_SEQ;
        for (Map<String, Object> frame : frames) {
            assertThat(frame.get("seq")).isEqualTo(expectedSeq);
            assertThat(frame.get("streamVersion")).isEqualTo(DiagnosisStreamContract.VERSION);
            expectedSeq++;
        }
    }

    @Test
    @DisplayName("next_step 整块事件含 safetyChecked=true")
    void nextStepSafetyChecked() throws Exception {
        String body = stream("connection refused", "OPENGAUSS");
        List<Map<String, Object>> frames = parseFrames(body);

        Map<String, Object> nextStep = frames.stream()
                .filter(frame -> DiagnosisStreamContract.EVENT_NEXT_STEP.equals(frame.get("event")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("缺少 next_step 事件"));

        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) nextStep.get("data");
        assertThat(data.get("safetyChecked")).isEqualTo(Boolean.TRUE);
        assertThat(data.get("nextStep")).isNotNull();
    }

    @Test
    @DisplayName("capabilities 声明的版本与事件集合与流式首帧完全一致")
    void capabilitiesMatchStreamContract() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/diagnosis/capabilities"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode root = MAPPER.readTree(result.getResponse().getContentAsString());
        String capabilityVersion = root.at("/data/streamVersion").asText();
        List<String> capabilityEvents =
                MAPPER.convertValue(root.at("/data/events"), new TypeReference<List<String>>() {});

        assertThat(capabilityVersion).isEqualTo(DiagnosisStreamContract.VERSION);
        assertThat(capabilityEvents).isEqualTo(DiagnosisStreamContract.EVENTS);

        Map<String, Object> firstFrame =
                parseFrames(stream("relation does not exist", "OPENGAUSS")).get(0);
        assertThat(firstFrame.get("streamVersion")).isEqualTo(capabilityVersion);
        assertThat(firstFrame.get("event")).isEqualTo(DiagnosisStreamContract.EVENT_STREAM_VERSION);
    }

    @Test
    @DisplayName("高危操作流式终态为 SAFETY_REJECTED，且不输出任何 chunk")
    void highRiskStreamReturnsSafetyRejectedTerminal() throws Exception {
        String body = stream("请使用 Runtime.getRuntime().exec 执行命令清理环境", "JAVA");
        List<Map<String, Object>> frames = parseFrames(body);
        List<String> names =
                frames.stream().map(frame -> String.valueOf(frame.get("event"))).toList();

        assertThat(names.get(0)).isEqualTo(DiagnosisStreamContract.EVENT_STREAM_VERSION);
        assertThat(names).doesNotContain(DiagnosisStreamContract.EVENT_CHUNK);
        assertThat(names).doesNotContain(DiagnosisStreamContract.EVENT_ERROR);
        assertThat(names.get(names.size() - 1)).isEqualTo(DiagnosisStreamContract.EVENT_FINAL);

        Map<String, Object> finalData = lastFrameData(frames);
        assertThat(finalData.get("generationStatus")).isEqualTo("SAFETY_REJECTED");
        assertThat(finalData.get("safetyCategory")).isEqualTo("JAVA_EXEC");
        assertThat(String.valueOf(finalData.get("nextStep"))).isNotBlank();
    }

    @Test
    @DisplayName("凭据类输入在流式通道以 error 事件结束，不产生 final 与 chunk")
    void credentialStreamReturnsErrorWithoutFinal() throws Exception {
        String body = stream("connect with password=abc123456", "JAVA");
        List<Map<String, Object>> frames = parseFrames(body);
        List<String> names =
                frames.stream().map(frame -> String.valueOf(frame.get("event"))).toList();

        assertThat(names)
                .containsExactly(DiagnosisStreamContract.EVENT_STREAM_VERSION, DiagnosisStreamContract.EVENT_ERROR);
        assertThat(names).doesNotContain(DiagnosisStreamContract.EVENT_FINAL, DiagnosisStreamContract.EVENT_CHUNK);
        Map<String, Object> errorData = lastFrameData(frames);
        assertThat(String.valueOf(errorData.get("message"))).contains("凭据");
    }

    @Test
    @DisplayName("首 chunk 早于 causes/citations/final，证明增量先于终态事件")
    void firstChunkPrecedesTerminalFrames() throws Exception {
        String body = stream("relation does not exist", "OPENGAUSS");
        List<Map<String, Object>> frames = parseFrames(body);
        List<String> names =
                frames.stream().map(frame -> String.valueOf(frame.get("event"))).toList();

        int firstChunk = names.indexOf(DiagnosisStreamContract.EVENT_CHUNK);
        int causes = names.indexOf(DiagnosisStreamContract.EVENT_CAUSES);
        int finalIndex = names.indexOf(DiagnosisStreamContract.EVENT_FINAL);
        assertThat(firstChunk).isGreaterThan(0);
        assertThat(firstChunk).isLessThan(causes);
        assertThat(causes).isLessThan(finalIndex);
    }

    @Test
    @DisplayName("流式正常结束持久化 stream_state=COMPLETED，同步问答保持 NOT_STREAMED")
    void streamStateDistinguishesStreamingAndSync() throws Exception {
        Map<String, Object> finalData = lastFrameData(parseFrames(stream("relation does not exist", "OPENGAUSS")));
        String streamQuestionId = String.valueOf(finalData.get("questionId"));
        String streamedState = jdbcTemplate.queryForObject(
                "select stream_state from diagnosis_answer where question_id = ?", String.class, streamQuestionId);
        assertThat(streamedState).isEqualTo("COMPLETED");

        MvcResult syncResult = mockMvc.perform(post("/api/v1/diagnosis/questions")
                        .header("X-Operator-Id", "it-diag-sync")
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"relation does not exist\",\"techStack\":\"OPENGAUSS\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode syncRoot = MAPPER.readTree(syncResult.getResponse().getContentAsString());
        String syncQuestionId = syncRoot.at("/data/questionId").asText();
        String syncState = jdbcTemplate.queryForObject(
                "select stream_state from diagnosis_answer where question_id = ?", String.class, syncQuestionId);
        assertThat(syncState).isEqualTo("NOT_STREAMED");
    }

    private Map<String, Object> lastFrameData(String body) throws Exception {
        List<Map<String, Object>> frames = parseFrames(body);
        return lastFrameData(frames);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> lastFrameData(List<Map<String, Object>> frames) {
        Map<String, Object> last = frames.get(frames.size() - 1);
        return (Map<String, Object>) last.get("data");
    }

    private String stream(String question, String techStack) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/diagnosis/questions/stream")
                        .header("X-Operator-Id", "it-diag-stream")
                        .header("X-Operator-Role", "STUDENT")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"" + question + "\",\"techStack\":\"" + techStack + "\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();
        result.getAsyncResult(60000);
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private List<Map<String, Object>> parseFrames(String body) throws Exception {
        List<Map<String, Object>> frames = new ArrayList<>();
        String normalized = body.replace("\r\n", "\n");
        for (String block : normalized.split("\n\n")) {
            String event = null;
            StringBuilder data = new StringBuilder();
            for (String line : block.split("\n")) {
                if (line.startsWith("event:")) {
                    event = line.substring("event:".length()).trim();
                } else if (line.startsWith("data:")) {
                    data.append(line.substring("data:".length()).trim());
                }
            }
            if (event == null || data.length() == 0) {
                continue;
            }
            Map<String, Object> frame = MAPPER.readValue(data.toString(), new TypeReference<Map<String, Object>>() {});
            frame.put("event", event);
            frames.add(frame);
        }
        return frames;
    }
}
