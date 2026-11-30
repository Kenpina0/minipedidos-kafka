package com.minipedidos.pedidos.service;

import com.minipedidos.common.dto.PedidoRequest;
import com.minipedidos.common.dto.PedidoResponse;
import com.minipedidos.common.event.PedidoCreadoEvent;
import com.minipedidos.pedidos.entity.PedidoEntity;
import com.minipedidos.pedidos.producer.KafkaEventProducer;
import com.minipedidos.pedidos.producer.RabbitPedidoProducer;
import com.minipedidos.pedidos.repository.PedidoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Pruebas basicas de la logica de negocio de pedidos.
 * Verifican que el pedido se persista (repositorio JPA) y que el mismo evento
 * de dominio se publique por los dos canales (RabbitMQ y Kafka).
 */
class PedidoServiceTest {

    private KafkaEventProducer kafkaProducer;
    private RabbitPedidoProducer rabbitProducer;
    private PedidoRepository pedidoRepository;
    private PedidoService service;

    @BeforeEach
    void setUp() {
        kafkaProducer = mock(KafkaEventProducer.class);
        rabbitProducer = mock(RabbitPedidoProducer.class);
        pedidoRepository = mock(PedidoRepository.class);

        Map<Long, PedidoEntity> store = new LinkedHashMap<>();
        AtomicLong secuencia = new AtomicLong(1000);

        when(pedidoRepository.save(any(PedidoEntity.class))).thenAnswer(inv -> {
            PedidoEntity e = inv.getArgument(0);
            if (e.getPedidoId() == null) {
                e.setPedidoId(secuencia.incrementAndGet());
            }
            store.put(e.getPedidoId(), e);
            return e;
        });
        when(pedidoRepository.findById(anyLong()))
                .thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0))));
        when(pedidoRepository.findAllByOrderByPedidoIdAsc())
                .thenAnswer(inv -> store.values().stream()
                        .sorted(Comparator.comparing(PedidoEntity::getPedidoId))
                        .toList());

        service = new PedidoService(pedidoRepository, kafkaProducer, rabbitProducer);
    }

    @Test
    @DisplayName("crearPedido persiste y publica en RabbitMQ y Kafka con estado PENDIENTE")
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

        verify(pedidoRepository, times(1)).save(any(PedidoEntity.class));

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
    @DisplayName("si Kafka falla, el pedido ya quedo persistido y Rabbit recibio el evento")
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

        verify(pedidoRepository, times(1)).save(any(PedidoEntity.class));
        verify(rabbitProducer, times(1)).enviarPedido(any());
    }
}
