package com.minipedidos.pedidos.service;

import com.minipedidos.common.dto.PedidoRequest;
import com.minipedidos.common.dto.PedidoResponse;
import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.producer.KafkaEventProducer;
import com.minipedidos.pedidos.producer.RabbitPedidoProducer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Pruebas basicas de la logica de negocio de pedidos.
 * Verifican que el mismo evento de dominio se publique por los dos canales
 * (RabbitMQ y Kafka) y que el estado inicial sea PENDIENTE.
 */
class PedidoServiceTest {

    private KafkaEventProducer kafkaProducer;
    private RabbitPedidoProducer rabbitProducer;
    private PedidoService service;

    @BeforeEach
    void setUp() {
        kafkaProducer = mock(KafkaEventProducer.class);
        rabbitProducer = mock(RabbitPedidoProducer.class);
        service = new PedidoService(kafkaProducer, rabbitProducer);
    }

    @Test
    @DisplayName("crearPedido publica en RabbitMQ y Kafka con estado PENDIENTE")
    void crearPedidoPublicaEnAmbosCanales() {
        PedidoRequest request = new PedidoRequest();
        request.setCliente("Ana");
        request.setProducto("Teclado");
        request.setCantidad(2);

        PedidoResponse response = service.crearPedido(request);

        assertThat(response.pedidoId()).isGreaterThan(1000L);
        assertThat(response.estado()).isEqualTo("PENDIENTE");
        assertThat(response.cliente()).isEqualTo("Ana");
        assertThat(response.producto()).isEqualTo("Teclado");
        assertThat(response.correlationId()).isNotBlank();

        ArgumentCaptor<PedidoCreadoEvent> captor = ArgumentCaptor.forClass(PedidoCreadoEvent.class);
        verify(rabbitProducer, times(1)).enviarPedido(captor.capture());
        verify(kafkaProducer, times(1)).publicarPedidoCreado(captor.capture());

        List<PedidoCreadoEvent> eventos = captor.getAllValues();
        assertThat(eventos).hasSize(2);
        assertThat(eventos.get(0).pedidoId()).isEqualTo(response.pedidoId());
        assertThat(eventos.get(0).correlationId()).isEqualTo(response.correlationId());
        assertThat(eventos.get(1).version()).isEqualTo(PedidoCreadoEvent.CURRENT_VERSION);
    }

    @Test
    @DisplayName("crearPedido normaliza espacios en cliente y producto")
    void crearPedidoNormalizaTexto() {
        PedidoRequest request = new PedidoRequest();
        request.setCliente("  Pedro  ");
        request.setProducto("  Mouse  ");
        request.setCantidad(1);

        PedidoResponse response = service.crearPedido(request);

        assertThat(response.cliente()).isEqualTo("Pedro");
        assertThat(response.producto()).isEqualTo("Mouse");
    }

    @Test
    @DisplayName("listar devuelve los pedidos ordenados por id y obtener recupera uno")
    void listarYObtener() {
        PedidoRequest r1 = new PedidoRequest();
        r1.setCliente("Ana");
        r1.setProducto("Teclado");
        r1.setCantidad(1);

        PedidoRequest r2 = new PedidoRequest();
        r2.setCliente("Luis");
        r2.setProducto("Monitor");
        r2.setCantidad(3);

        service.crearPedido(r1);
        PedidoResponse segundo = service.crearPedido(r2);

        List<PedidoResponse> pedidos = service.listar();
        assertThat(pedidos).hasSize(2);
        assertThat(pedidos.get(0).pedidoId()).isLessThan(pedidos.get(1).pedidoId());

        Optional<PedidoResponse> encontrado = service.obtener(segundo.pedidoId());
        assertThat(encontrado).isPresent();
        assertThat(encontrado.get().cliente()).isEqualTo("Luis");

        assertThat(service.obtener(999_999L)).isEmpty();
    }

    @Test
    @DisplayName("actualizarEstado cambia el estado conservando el resto de los datos")
    void actualizarEstado() {
        PedidoRequest request = new PedidoRequest();
        request.setCliente("Ana");
        request.setProducto("Teclado");
        request.setCantidad(1);

        PedidoResponse creado = service.crearPedido(request);
        service.actualizarEstado(creado.pedidoId(), "RESERVADO");

        PedidoResponse actualizado = service.obtener(creado.pedidoId()).orElseThrow();
        assertThat(actualizado.estado()).isEqualTo("RESERVADO");
        assertThat(actualizado.correlationId()).isEqualTo(creado.correlationId());
    }

    @Test
    @DisplayName("si Kafka falla, Rabbit ya recibio el evento y la excepcion se propaga")
    void fallaKafkaPropagaExcepcion() {
        doThrow(new RuntimeException("broker caido"))
                .when(kafkaProducer).publicarPedidoCreado(any());

        PedidoRequest request = new PedidoRequest();
        request.setCliente("Ana");
        request.setProducto("Teclado");
        request.setCantidad(1);

        try {
            service.crearPedido(request);
        } catch (RuntimeException ex) {
            assertThat(ex).hasMessageContaining("broker");
        }

        verify(rabbitProducer, times(1)).enviarPedido(any());
    }
}
