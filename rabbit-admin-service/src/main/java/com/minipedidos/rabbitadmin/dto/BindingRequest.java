package com.minipedidos.rabbitadmin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record BindingRequest(
        @NotBlank String destination,
        @Pattern(regexp = "QUEUE|EXCHANGE", message = "destinationType debe ser QUEUE o EXCHANGE")
        String destinationType,
        @NotBlank String exchange,
        @NotBlank String routingKey
) {
}
