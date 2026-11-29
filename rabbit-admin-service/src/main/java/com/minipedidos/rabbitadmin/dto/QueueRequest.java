package com.minipedidos.rabbitadmin.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.Map;

public record QueueRequest(
        @NotBlank String name,
        boolean durable,
        Map<String, Object> arguments
) {
}
