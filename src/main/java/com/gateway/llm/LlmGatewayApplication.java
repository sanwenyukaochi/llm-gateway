package com.gateway.llm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@EnableCaching
public class LlmGatewayApplication {

    static void main(String[] args) {
        SpringApplication.run(LlmGatewayApplication.class, args);
    }

}
