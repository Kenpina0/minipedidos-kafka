package com.minipedidos.pedidos.dto;

import com.minipedidos.common.dto.PedidoRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pruebas de validacion de payloads: los mensajes invalidos deben ser
 * rechazados en el borde y nunca llegar a los topicos.
 */
class PedidoRequestValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    @DisplayName("un pedido completo no genera violaciones")
    void pedidoValido() {
        PedidoRequest request = new PedidoRequest("Ana", "Teclado", 2);
        assertThat(validator.validate(request)).isEmpty();
    }

    @Test
    @DisplayName("cliente y producto vacios generan violaciones")
    void camposObligatorios() {
        PedidoRequest request = new PedidoRequest("   ", "", 1);
        Set<ConstraintViolation<PedidoRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(2);
        assertThat(violations).extracting(v -> v.getPropertyPath().toString())
                .containsExactlyInAnyOrder("cliente", "producto");
    }

    @Test
    @DisplayName("la cantidad debe ser al menos 1")
    void cantidadMinima() {
        PedidoRequest request = new PedidoRequest("Ana", "Teclado", 0);
        Set<ConstraintViolation<PedidoRequest>> violations = validator.validate(request);

        assertThat(violations).hasSize(1);
        assertThat(violations.iterator().next().getMessage()).contains("mayor o igual a 1");
    }

    @Test
    @DisplayName("el producto no puede superar 120 caracteres")
    void productoDemasiadoLargo() {
        PedidoRequest request = new PedidoRequest("Ana", "X".repeat(121), 1);
        assertThat(validator.validate(request)).hasSize(1);
    }
}
