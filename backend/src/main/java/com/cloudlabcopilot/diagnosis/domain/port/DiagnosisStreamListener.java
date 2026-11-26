package com.cloudlabcopilot.diagnosis.domain.port;

/**
 * 流式诊断事件监听器。
 *
 * <p>领域层只暴露发送动作与取消状态，不引入 SseEmitter 等 Web 类型。
 */
public interface DiagnosisStreamListener {

    void onEvent(String name, Object payload);

    void onDelta(String section, String text);

    void onComplete();

    void onError(Throwable error);

    boolean isCancelled();
}
