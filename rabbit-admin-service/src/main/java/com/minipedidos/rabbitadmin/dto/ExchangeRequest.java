package com.minipedidos.rabbitadmin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ExchangeRequest(
        @NotBlank String name,
        @Pattern(regexp = "direct|topic|fanout|headers",
                message = "El tipo debe ser direct, topic, fanout o headers")
        String type,
        boolean durable
) {
}
