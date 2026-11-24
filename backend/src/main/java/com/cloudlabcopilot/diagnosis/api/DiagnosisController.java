package com.cloudlabcopilot.diagnosis.api;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.cloudlabcopilot.common.response.ApiResponse;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.application.DiagnosisService;
import com.cloudlabcopilot.diagnosis.domain.port.ChatProviderPort;

@RestController
@RequestMapping("/api/v1/diagnosis")
public class DiagnosisController {

    private static final String STREAM_VERSION = "2.0";
    private static final int CHUNK_MAX = 150;

    private final DiagnosisService service;
    private final Optional<ChatProviderPort> chatProvider;

    public DiagnosisController(DiagnosisService service, Optional<ChatProviderPort> chatProvider) {
        this.service = service;
        this.chatProvider = chatProvider;
    }

    /**
     * 同步问答诊断接口
     */
    @PostMapping("/questions")
    public ApiResponse<AnswerView> ask(@RequestBody AskRequest req) {
        return ApiResponse.success(service.ask(req));
    }

    /**
     * SSE 实时流式诊断接口（支持前端打字机效果）
     */
    @PostMapping(value = "/questions/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody AskRequest req) {
        SseEmitter emitter = new SseEmitter(60000L);
        int[] seq = {0};
        try {
            AnswerView answer = service.ask(req);
            send(emitter, seq, "stream_version", Map.of("streamVersion", STREAM_VERSION));
            send(
                    emitter,
                    seq,
                    "context",
                    Map.of(
                            "techStack", nvl(answer.techStack()),
                            "contextCompleteness", nvl(answer.contextCompleteness())));
            send(emitter, seq, "restate", Map.of("restate", nvl(answer.restate())));

            String explanation = nvl(answer.explanation());
            for (int i = 0; i < explanation.length(); i += CHUNK_MAX) {
                String delta = explanation.substring(i, Math.min(i + CHUNK_MAX, explanation.length()));
                send(emitter, seq, "chunk", Map.of("section", "EXPLANATION", "delta", delta));
            }

            send(emitter, seq, "causes", Map.of("causes", answer.causes()));
            send(emitter, seq, "citations", Map.of("citations", answer.citations()));
            send(emitter, seq, "next_step", Map.of("nextStep", answer.nextStep(), "safetyChecked", true));

            if (!"NORMAL".equals(answer.generationStatus())) {
                send(emitter, seq, "degraded", Map.of("generationStatus", answer.generationStatus()));
            }

            send(emitter, seq, "final", answer);
            emitter.complete();
        } catch (Exception e) {
            try {
                send(
                        emitter,
                        seq,
                        "error",
                        Map.of("message", e.getMessage() == null ? "stream error" : e.getMessage()));
            } catch (Exception ignored) {
                // ignore send failure
            }
            emitter.completeWithError(e);
        }
        return emitter;
    }

    /**
     * 华为云 MaaS 连通性在线测试接口
     */
    @PostMapping("/test-maas")
    public ApiResponse<Map<String, Object>> testMaas() {
        return ApiResponse.success(service.testMaasConnection());
    }

    /**
     * 查询当前智能体运行能力与 MaaS 配置状态
     */
    @GetMapping("/capabilities")
    public ApiResponse<Map<String, Object>> capabilities() {
        String activeProvider = chatProvider.map(ChatProviderPort::providerType).orElse("NONE");
        boolean isConfigured = chatProvider.map(ChatProviderPort::isConfigured).orElse(false);

        return ApiResponse.success(Map.of(
                "provider",
                activeProvider,
                "configured",
                isConfigured,
                "streamVersion",
                STREAM_VERSION,
                "events",
                List.of(
                        "stream_version",
                        "context",
                        "restate",
                        "chunk",
                        "causes",
                        "citations",
                        "next_step",
                        "degraded",
                        "final",
                        "error"),
                "status",
                isConfigured ? "HUAWEI_MAAS_ONLINE" : "LOCAL_FALLBACK_READY",
                "note",
                isConfigured ? "已连接华为云 MaaS 大模型服务" : "当前为 Java 专属本地感知与知识库高可用模式（未配置 API Key）"));
    }

    private void send(SseEmitter emitter, int[] seq, String name, Object data) throws IOException {
        seq[0]++;
        Map<String, Object> payload = new HashMap<>();
        payload.put("seq", seq[0]);
        payload.put("streamVersion", STREAM_VERSION);
        payload.put("event", name);
        payload.put("data", data);
        emitter.send(SseEmitter.event().name(name).data(payload));
    }

    private String nvl(String s) {
        return s == null ? "" : s;
    }
}
