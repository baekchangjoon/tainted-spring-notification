package com.tainted.notification.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redis는 Spring Boot 자동구성의 StringRedisTemplate을 그대로 쓴다.
 * ObjectMapper는 Notification JSON 직렬화에 공유하기 위해 별도 빈으로 등록한다.
 */
@Configuration
public class RedisConfig {

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper().registerModule(new JavaTimeModule());
    }
}
