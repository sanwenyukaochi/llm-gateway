package com.gateway.llm;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = "gateway.deployment.api-key=test-only-key")
class LlmGatewayApplicationTests {

    @Test
    void contextLoads() {}
}
