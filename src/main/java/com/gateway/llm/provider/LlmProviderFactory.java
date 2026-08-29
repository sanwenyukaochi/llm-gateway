package com.gateway.llm.provider;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LlmProviderFactory {

    @Value("${llm.provider}")
    private String activeProvider;

    private final OpenAiProvider openAiProvider;

    private final AzureOpenAiProvider azureOpenAiProvider;

    private final HuggingFaceProvider huggingFaceProvider;

    private final DeepSeekProvider deepSeekProvider;

    public LlmProvider getProvider() {
        return switch (activeProvider.toLowerCase()) {
            case "openai" -> openAiProvider;
            case "azure" -> azureOpenAiProvider;
            case "huggingface" -> huggingFaceProvider;
            case "deepseek" -> deepSeekProvider;
            default -> throw new IllegalArgumentException("Unsupported provider: " + activeProvider);
        };
    }
}