package com.gateway.llm.provider;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class LlmProviderFactory {

    @Value("${llm.provider}")
    private String activeProvider;

    @Autowired
    private OpenAiProvider openAiProvider;

    @Autowired
    private AzureOpenAiProvider azureOpenAiProvider;

    @Autowired
    private HuggingFaceProvider huggingFaceProvider;

    public LlmProvider getProvider() {
        return switch (activeProvider.toLowerCase()) {
            case "openai" -> openAiProvider;
            case "azure" -> azureOpenAiProvider;
            case "huggingface" -> huggingFaceProvider;
            default -> throw new IllegalArgumentException("Unsupported provider: " + activeProvider);
        };
    }
}