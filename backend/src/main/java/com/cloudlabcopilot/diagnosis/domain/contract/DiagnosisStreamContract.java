package com.cloudlabcopilot.diagnosis.domain.contract;

import java.util.List;

/**
 * SSE 流式诊断契约的单一事实源。
 *
 * <p>实现与测试均只引用此处常量，禁止在 Controller 或测试中重复书写版本号与事件名。
 */
public final class DiagnosisStreamContract {

    public static final String VERSION = "2.0";

    public static final int FIRST_SEQ = 1;

    public static final String EVENT_STREAM_VERSION = "stream_version";
    public static final String EVENT_CONTEXT = "context";
    public static final String EVENT_RESTATE = "restate";
    public static final String EVENT_CHUNK = "chunk";
    public static final String EVENT_CAUSES = "causes";
    public static final String EVENT_CITATIONS = "citations";
    public static final String EVENT_NEXT_STEP = "next_step";
    public static final String EVENT_DEGRADED = "degraded";
    public static final String EVENT_FINAL = "final";
    public static final String EVENT_ERROR = "error";

    /**
     * 事件全集，顺序与 {@code /capabilities} 对外声明一致。
     */
    public static final List<String> EVENTS = List.of(
            EVENT_STREAM_VERSION,
            EVENT_CONTEXT,
            EVENT_RESTATE,
            EVENT_CHUNK,
            EVENT_CAUSES,
            EVENT_CITATIONS,
            EVENT_NEXT_STEP,
            EVENT_DEGRADED,
            EVENT_FINAL,
            EVENT_ERROR);

    private DiagnosisStreamContract() {
        throw new UnsupportedOperationException("contract constants only");
    }
}
