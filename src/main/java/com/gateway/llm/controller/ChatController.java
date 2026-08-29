package com.gateway.llm.controller;

import com.gateway.llm.dto.ChatRequest;
import com.gateway.llm.dto.ChatResponse;
import com.gateway.llm.service.LlmGatewayService;

import jakarta.validation.Valid;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
public class ChatController {

    private final LlmGatewayService llmGatewayService;

    @PostMapping
    public Mono<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        return llmGatewayService.chat(request);
    }
}
