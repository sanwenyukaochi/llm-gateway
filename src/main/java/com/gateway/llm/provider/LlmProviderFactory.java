package com.gateway.llm.provider;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LlmProviderFactory {

    private final OpenAiProvider openAiProvider;

    private final AzureOpenAiProvider azureOpenAiProvider;

    private final HuggingFaceProvider huggingFaceProvider;

    private final DeepSeekProvider deepSeekProvider;

    public LlmProvider getProvider(String model) {
        return switch (model) {
            case "openai" -> openAiProvider;
            case "azure" -> azureOpenAiProvider;
            case "huggingface" -> huggingFaceProvider;
            case "deepseek" -> deepSeekProvider;
            default -> throw new IllegalArgumentException("Unsupported provider: " + model);
        };
    }
}
