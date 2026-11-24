package com.cloudlabcopilot.diagnosis.domain.port;

import java.util.List;
import java.util.function.Consumer;

public interface ChatProviderPort {

    String providerType();

    boolean isConfigured();

    ChatResponse chat(ChatRequest request);

    String promptVersion();

    /**
     * 流式调用支持（默认实现为同步降级）
     */
    default void streamChat(ChatRequest request, Consumer<String> onDelta, Runnable onComplete, Consumer<Throwable> onError) {
        try {
            ChatResponse resp = chat(request);
            if (resp != null && resp.content() != null) {
                onDelta.accept(resp.content());
            }
            onComplete.run();
        } catch (Throwable t) {
            onError.accept(t);
        }
    }

    record ChatRequest(String systemPrompt, List<ChatMessage> messages, int maxOutputChars) {
    }

    record ChatMessage(String role, String content) {
    }

    record ChatResponse(String content, String modelId, int elapsedMs) {
    }

    class ProviderException extends RuntimeException {

        private final String category;

        public ProviderException(String category, String message) {
            super(message);
            this.category = category;
        }

        public ProviderException(String category, String message, Throwable cause) {
            super(message, cause);
            this.category = category;
        }

        public String getCategory() {
            return category;
        }
    }
}
