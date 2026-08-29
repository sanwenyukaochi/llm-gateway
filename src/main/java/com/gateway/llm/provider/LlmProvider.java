package com.gateway.llm.provider;

import java.util.Map;
import reactor.core.publisher.Mono;

public interface LlmProvider {
    Mono<String> generateText(String prompt, Map<String, Object> options);

    Mono<String> generateChat(
            String conversationId, String userMessage, Map<String, Object> options);
}
