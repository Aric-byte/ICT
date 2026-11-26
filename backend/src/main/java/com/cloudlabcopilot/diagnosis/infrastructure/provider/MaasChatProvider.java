package com.cloudlabcopilot.diagnosis.infrastructure.provider;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.cloudlabcopilot.diagnosis.domain.port.ChatProviderPort;
import com.cloudlabcopilot.diagnosis.infrastructure.config.DiagnosisProperties;
import com.cloudlabcopilot.diagnosis.infrastructure.security.SecretMasker;

/**
 * 华为云 MaaS (ModelArts Studio) 大模型真实接入客户端
 * 支持同步调用与 SSE 流式 Token 实时下发
 */
@Component
@ConditionalOnProperty(name = "cloudlab.diagnosis.provider.type", havingValue = "MAAS")
public class MaasChatProvider implements ChatProviderPort {

    private static final Logger log = LoggerFactory.getLogger(MaasChatProvider.class);

    private final DiagnosisProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public MaasChatProvider(DiagnosisProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.getProvider().getSyncTimeoutMs()))
                .build();
    }

    @Override
    public String providerType() {
        return "MAAS";
    }

    @Override
    public boolean isConfigured() {
        DiagnosisProperties.Provider p = properties.getProvider();
        return p.getEndpointUrl() != null
                && !p.getEndpointUrl().isBlank()
                && !p.getEndpointUrl().contains("待核实")
                && p.getApiKey() != null
                && !p.getApiKey().isBlank();
    }

    @Override
    public ChatResponse chat(ChatRequest request) {
        if (!isConfigured()) {
            throw new ProviderException("AI_UNCONFIGURED", "华为云 MaaS 接入点 (endpointUrl) 或 API Key 未配置");
        }

        long start = System.currentTimeMillis();
        DiagnosisProperties.Provider p = properties.getProvider();
        try {
            String jsonPayload = buildPayload(request, false);
            HttpRequest.Builder httpReqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(p.getEndpointUrl()))
                    .timeout(Duration.ofMillis(p.getSyncTimeoutMs()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload));

            applyAuthHeader(httpReqBuilder, p);

            HttpResponse<String> resp = httpClient.send(httpReqBuilder.build(), HttpResponse.BodyHandlers.ofString());
            int statusCode = resp.statusCode();
            if (statusCode < 200 || statusCode >= 300) {
                log.warn(
                        "华为云 MaaS 响应非 2xx: status={}, bodySummary={}", statusCode, SecretMasker.summarize(resp.body()));
                throw new ProviderException(
                        "AI_HTTP_ERROR",
                        "华为云 MaaS 返回状态码: " + statusCode + ", 响应摘要: " + SecretMasker.summarize(resp.body()));
            }

            JsonNode root = objectMapper.readTree(resp.body());
            JsonNode choices = root.path("choices");
            if (choices.isArray() && !choices.isEmpty()) {
                String reply = choices.get(0).path("message").path("content").asText();
                int elapsed = (int) (System.currentTimeMillis() - start);
                log.info("华为云 MaaS 同步调用成功，耗时 {} ms，模型: {}", elapsed, p.getModelName());
                return new ChatResponse(reply, p.getModelName(), elapsed);
            }
            throw new ProviderException("AI_EMPTY_RESPONSE", "华为云 MaaS 返回内容为空");
        } catch (ProviderException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用华为云 MaaS 发生异常", e);
            throw new ProviderException("AI_CALL_FAILED", "华为云 MaaS 通信失败: " + e.getMessage(), e);
        }
    }

    @Override
    public void streamChat(
            ChatRequest request, Consumer<String> onDelta, Runnable onComplete, Consumer<Throwable> onError) {
        if (!isConfigured()) {
            onError.accept(new ProviderException("AI_UNCONFIGURED", "华为云 MaaS 接入点或 API Key 未配置"));
            return;
        }

        DiagnosisProperties.Provider p = properties.getProvider();
        try {
            String jsonPayload = buildPayload(request, true);
            HttpRequest.Builder httpReqBuilder = HttpRequest.newBuilder()
                    .uri(URI.create(p.getEndpointUrl()))
                    .timeout(Duration.ofMillis(p.getStreamTimeoutMs()))
                    .header("Content-Type", "application/json")
                    .header("Accept", "text/event-stream")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload));

            applyAuthHeader(httpReqBuilder, p);

            HttpResponse<InputStream> resp =
                    httpClient.send(httpReqBuilder.build(), HttpResponse.BodyHandlers.ofInputStream());
            int statusCode = resp.statusCode();
            if (statusCode < 200 || statusCode >= 300) {
                try (InputStream is = resp.body()) {
                    String errBody = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    throw new ProviderException(
                            "AI_HTTP_ERROR",
                            "MaaS 流式接口异常: " + statusCode + ", 响应摘要: " + SecretMasker.summarize(errBody));
                }
            }

            try (BufferedReader reader =
                    new BufferedReader(new InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isBlank() || line.startsWith(":")) {
                        continue;
                    }
                    if (line.startsWith("data:")) {
                        String data = line.substring(5).trim();
                        if ("[DONE]".equals(data)) {
                            break;
                        }
                        try {
                            JsonNode node = objectMapper.readTree(data);
                            JsonNode choices = node.path("choices");
                            if (choices.isArray() && !choices.isEmpty()) {
                                JsonNode delta = choices.get(0).path("delta");
                                String content = delta.path("content").asText(null);
                                if (content != null && !content.isEmpty()) {
                                    onDelta.accept(content);
                                }
                            }
                        } catch (Exception ignored) {
                            // 忽略单个 chunk 畸变
                        }
                    }
                }
            }
            onComplete.run();
        } catch (Throwable t) {
            log.error("华为云 MaaS 流式通信失败", t);
            onError.accept(t);
        }
    }

    @Override
    public String promptVersion() {
        return properties.getProvider().getPromptVersion();
    }

    private String buildPayload(ChatRequest request, boolean stream) throws Exception {
        DiagnosisProperties.Provider p = properties.getProvider();
        List<Map<String, String>> messages = new ArrayList<>();
        if (request.systemPrompt() != null && !request.systemPrompt().isBlank()) {
            messages.add(Map.of("role", "system", "content", request.systemPrompt()));
        }
        for (ChatMessage msg : request.messages()) {
            messages.add(Map.of("role", msg.role(), "content", msg.content()));
        }

        Map<String, Object> reqBody = new HashMap<>();
        reqBody.put("model", p.getModelName() != null && !p.getModelName().isBlank() ? p.getModelName() : "default");
        reqBody.put("messages", messages);
        reqBody.put("temperature", 0.3);
        reqBody.put("stream", stream);

        return objectMapper.writeValueAsString(reqBody);
    }

    private void applyAuthHeader(HttpRequest.Builder builder, DiagnosisProperties.Provider p) {
        String key = p.getApiKey().trim();
        String mode = p.getAuthMode() != null ? p.getAuthMode().toUpperCase() : "AUTO";

        if ("IAM_TOKEN".equals(mode)) {
            builder.header("X-Auth-Token", key);
        } else if ("BEARER".equals(mode) || key.startsWith("sk-") || "AUTO".equals(mode)) {
            builder.header("Authorization", "Bearer " + key);
        } else {
            builder.header("X-Auth-Token", key);
        }
    }
}
