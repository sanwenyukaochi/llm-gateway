package com.gateway.llm.controller;

import com.gateway.llm.dto.GenerateRequest;
import com.gateway.llm.dto.GenerateResponse;
import com.gateway.llm.service.LlmGatewayService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/generate")
@RequiredArgsConstructor
public class TextGenerationController {

    private final LlmGatewayService llmGatewayService;

    @PostMapping
    public Mono<GenerateResponse> generate(@Valid @RequestBody GenerateRequest request) {
        return llmGatewayService.generateText(request);
    }

    @PostMapping("/cached")
    public Mono<GenerateResponse> generateWithCache(@Valid @RequestBody GenerateRequest request) {
        return llmGatewayService.generateTextCached(request);
    }
}
