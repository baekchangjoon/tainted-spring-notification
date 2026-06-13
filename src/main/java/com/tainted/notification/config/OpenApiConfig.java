package com.tainted.notification.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {
    @Bean
    public OpenAPI notificationOpenApi() {
        return new OpenAPI().info(new Info()
                .title("notification-service API")
                .version("0.1.0")
                .description("Kafka 이벤트 소비 기반 알림 생성 및 조회 (consumer-only, no outbound REST)"));
    }
}
