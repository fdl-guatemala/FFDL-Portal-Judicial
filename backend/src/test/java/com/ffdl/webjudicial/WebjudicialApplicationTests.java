package com.ffdl.webjudicial;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(properties = "app.security.bootstrap.enabled=false")
class WebjudicialApplicationTests {

    @DynamicPropertySource
    static void jwtSecret(DynamicPropertyRegistry registry) {
        String secret = Base64.getEncoder().encodeToString(new SecureRandom().generateSeed(32));
        registry.add("app.security.jwt.secret", () -> secret);
    }

	@Test
	void contextLoads() {
	}

}
