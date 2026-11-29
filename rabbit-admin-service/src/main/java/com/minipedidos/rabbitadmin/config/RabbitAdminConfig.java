package com.minipedidos.rabbitadmin.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.support.BasicAuthenticationInterceptor;
import org.springframework.web.client.RestClient;

/** Cliente HTTP para la API de administración de RabbitMQ. */
@Configuration
public class RabbitAdminConfig {

    @Bean
    public RestClient rabbitManagementClient(
            @Value("${app.rabbit.management-url}") String baseUrl,
            @Value("${app.rabbit.username}") String username,
            @Value("${app.rabbit.password}") String password) {

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestInterceptor(new BasicAuthenticationInterceptor(username, password))
                .build();
    }
}
