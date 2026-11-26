package com.cloudlabcopilot.diagnosis.api;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.cloudlabcopilot.common.response.ApiResponse;
import com.cloudlabcopilot.common.response.ErrorCode;
import com.cloudlabcopilot.common.security.CurrentOperator;
import com.cloudlabcopilot.common.security.OperatorPrincipal;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AnswerView;
import com.cloudlabcopilot.diagnosis.api.dto.DiagnosisDtos.AskRequest;
import com.cloudlabcopilot.diagnosis.application.DiagnosisRateLimitGuard;
import com.cloudlabcopilot.diagnosis.application.DiagnosisService;
import com.cloudlabcopilot.diagnosis.domain.contract.DiagnosisStreamContract;
import com.cloudlabcopilot.diagnosis.domain.port.ChatProviderPort;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisRateLimitPort;
import com.cloudlabcopilot.diagnosis.domain.port.DiagnosisStreamListener;

@RestController
@RequestMapping("/api/v1/diagnosis")
public class DiagnosisController {

    private final DiagnosisService service;
    private final DiagnosisRateLimitGuard rateLimitGuard;
    private final Optional<ChatProviderPort> chatProvider;
    private final ThreadPoolTaskExecutor streamExecutor;

    public DiagnosisController(
            DiagnosisService service,
            DiagnosisRateLimitGuard rateLimitGuard,
            Optional<ChatProviderPort> chatProvider,
            @Qualifier("diagnosisStreamExecutor") ThreadPoolTaskExecutor streamExecutor) {
        this.service = service;
        this.rateLimitGuard = rateLimitGuard;
        this.chatProvider = chatProvider;
        this.streamExecutor = streamExecutor;
    }

    /**
     * 同步问答诊断接口
     */
    @PostMapping("/questions")
    public ApiResponse<AnswerView> ask(@RequestBody AskRequest req, @CurrentOperator OperatorPrincipal op) {
        rateLimitGuard.checkOrThrow(op.operatorId());
        return ApiResponse.success(service.ask(req, op.operatorId()));
    }

    /**
     * SSE 实时流式诊断接口：异步执行 + 心跳 + 断连取消，首帧同步下发 stream_version。
     */
    @PostMapping(value = "/questions/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@RequestBody AskRequest req, @CurrentOperator OperatorPrincipal op) {
        DiagnosisRateLimitPort.RateLimitResult permit = rateLimitGuard.tryAcquire(op.operatorId());
        if (!permit.allowed()) {
            SseEmitter limited = new SseEmitter(0L);
            AtomicInteger limitedSeq = new AtomicInteger(0);
            try {
                send(
                        limited,
                        limitedSeq,
                        DiagnosisStreamContract.EVENT_STREAM_VERSION,
                        Map.of("streamVersion", DiagnosisStreamContract.VERSION));
                send(
                        limited,
                        limitedSeq,
                        DiagnosisStreamContract.EVENT_ERROR,
                        Map.<String, Object>of(
                                "message",
                                ErrorCode.DIAGNOSIS_RATE_LIMITED.getMessage(),
                                "errorCode",
                                ErrorCode.DIAGNOSIS_RATE_LIMITED.name(),
                                "retryAfterSeconds",
                                permit.retryAfterSeconds()));
            } catch (IOException ignored) {
                // 客户端已断开
            }
            limited.complete();
            return limited;
        }

        SseEmitter emitter = new SseEmitter(60000L);
        AtomicInteger seq = new AtomicInteger(0);
        AtomicBoolean cancelled = new AtomicBoolean(false);
        ScheduledExecutorService heartbeat = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "diag-heartbeat");
            thread.setDaemon(true);
            return thread;
        });
        emitter.onCompletion(() -> {
            cancelled.set(true);
            heartbeat.shutdownNow();
        });
        emitter.onTimeout(() -> {
            cancelled.set(true);
            heartbeat.shutdownNow();
            emitter.complete();
        });
        emitter.onError(e -> {
            cancelled.set(true);
            heartbeat.shutdownNow();
        });

        try {
            send(
                    emitter,
                    seq,
                    DiagnosisStreamContract.EVENT_STREAM_VERSION,
                    Map.of("streamVersion", DiagnosisStreamContract.VERSION));
        } catch (IOException e) {
            cancelled.set(true);
            emitter.completeWithError(e);
            heartbeat.shutdownNow();
            return emitter;
        }

        heartbeat.scheduleAtFixedRate(
                () -> {
                    if (cancelled.get()) {
                        return;
                    }
                    try {
                        emitter.send(SseEmitter.event().comment("heartbeat"));
                    } catch (Exception e) {
                        cancelled.set(true);
                    }
                },
                15000,
                15000,
                TimeUnit.MILLISECONDS);

        try {
            streamExecutor.execute(() -> {
                DiagnosisStreamListener listener = new SseListener(emitter, seq, cancelled);
                try {
                    service.askStreaming(req, op.operatorId(), listener);
                } catch (Exception e) {
                    listener.onError(e);
                } finally {
                    heartbeat.shutdownNow();
                }
            });
        } catch (RejectedExecutionException e) {
            heartbeat.shutdownNow();
            try {
                send(
                        emitter,
                        seq,
                        DiagnosisStreamContract.EVENT_ERROR,
                        Map.of("message", "流式并发已达上限，请稍后重试", "errorCode", "DIAGNOSIS_STREAM_LIMIT_REACHED"));
            } catch (IOException ignored) {
                // 客户端已断开
            }
            emitter.complete();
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
                DiagnosisStreamContract.VERSION,
                "events",
                DiagnosisStreamContract.EVENTS,
                "status",
                isConfigured ? "HUAWEI_MAAS_ONLINE" : "LOCAL_FALLBACK_READY",
                "note",
                isConfigured ? "已连接华为云 MaaS 大模型服务" : "当前为 Java 专属本地感知与知识库高可用模式（未配置 API Key）"));
    }

    private void send(SseEmitter emitter, AtomicInteger seq, String name, Object data) throws IOException {
        int current = seq.incrementAndGet();
        Map<String, Object> payload = new HashMap<>();
        payload.put("seq", current);
        payload.put("streamVersion", DiagnosisStreamContract.VERSION);
        payload.put("event", name);
        payload.put("data", data);
        emitter.send(SseEmitter.event().name(name).data(payload));
    }

    private final class SseListener implements DiagnosisStreamListener {

        private final SseEmitter emitter;
        private final AtomicInteger seq;
        private final AtomicBoolean cancelled;

        private SseListener(SseEmitter emitter, AtomicInteger seq, AtomicBoolean cancelled) {
            this.emitter = emitter;
            this.seq = seq;
            this.cancelled = cancelled;
        }

        @Override
        public void onEvent(String name, Object payload) {
            if (cancelled.get()) {
                return;
            }
            try {
                send(emitter, seq, name, payload);
            } catch (IOException e) {
                cancelled.set(true);
            }
        }

        @Override
        public void onDelta(String section, String text) {
            onEvent(DiagnosisStreamContract.EVENT_CHUNK, Map.of("section", section, "delta", text));
        }

        @Override
        public void onComplete() {
            if (!cancelled.get()) {
                emitter.complete();
            }
        }

        @Override
        public void onError(Throwable error) {
            if (cancelled.get()) {
                return;
            }
            try {
                send(
                        emitter,
                        seq,
                        DiagnosisStreamContract.EVENT_ERROR,
                        Map.of(
                                "message",
                                error.getMessage() == null ? "stream error" : error.getMessage(),
                                "errorCode",
                                "STREAM_FAILED"));
            } catch (IOException ignored) {
                // 客户端已断开
            }
            emitter.complete();
        }

        @Override
        public boolean isCancelled() {
            return cancelled.get();
        }
    }
}
