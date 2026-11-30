package com.cloudlabcopilot.diagnosis.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import com.cloudlabcopilot.diagnosis.domain.contract.DiagnosisStreamContract;

import lombok.Data;

@Data
@Component
@ConfigurationProperties(prefix = "cloudlab.diagnosis")
public class DiagnosisProperties {

    private Retention retention = new Retention();
    private Stream stream = new Stream();
    private Provider provider = new Provider();
    private Vector vector = new Vector();
    private SessionContext sessionContext = new SessionContext();

    @Data
    public static class Retention {
        private int days = 90;
    }

    @Data
    public static class Stream {
        private String version = DiagnosisStreamContract.VERSION;
        private int heartbeatMs = 15000;
        private int chunkMaxChars = 200;
        private int connectTimeoutMs = 2000;
    }

    @Data
    public static class Provider {
        /**
         * 提供者类型: NONE | MAAS | OPENAI_COMPATIBLE
         */
        private String type = "NONE";

        /**
         * 华为云 MaaS 或 OpenAI 兼容端点 URL
         * 示例: https://infer-modelarts-cn-southwest-2.myhuaweicloud.com/v1/chat/completions
         */
        private String endpointUrl = "";

        /**
         * 模型名称，如 pangu-alpha、deepseek-r1、qwen2.5-72b 等
         */
        private String modelName = "default";

        /**
         * 认证模式: AUTO (自动识别) | BEARER (Authorization: Bearer <key>) | IAM_TOKEN (X-Auth-Token: <token>)
         */
        private String authMode = "AUTO";

        /**
         * API Key 或 Token
         */
        private String apiKey = "";

        private int syncTimeoutMs = 30000;
        private int streamTimeoutMs = 60000;
        private int maxRetries = 2;
        private String promptVersion = "java-diag-v2";
    }

    @Data
    public static class Vector {
        private boolean enabled = false;
        private int timeoutMs = 500;
    }

    @Data
    public static class SessionContext {
        private int timeoutMs = 300;
        private int maxEnvItems = 20;
        private int maxRecentRecords = 5;
        private int maxValueLength = 200;
    }
}
