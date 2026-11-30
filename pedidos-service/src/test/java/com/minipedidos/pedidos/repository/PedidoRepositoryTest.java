package com.minipedidos.pedidos.repository;

import com.minipedidos.pedidos.entity.PedidoEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Prueba de integracion del repositorio JPA usando H2 en memoria.
 * Verifica que el CRUD realmente persiste y ordena por id, igual que lo hara
 * contra PostgreSQL en la nube.
 */
@DataJpaTest
class PedidoRepositoryTest {

    @Autowired
    private PedidoRepository repository;

    @Test
    @DisplayName("save genera id y findAllByOrderByPedidoIdAsc devuelve los pedidos ordenados")
    void persisteYListaOrdenado() {
        PedidoEntity primero = repository.save(new PedidoEntity(
                "Ana", "Teclado", 2, "PENDIENTE", Instant.now(), UUID.randomUUID().toString()));
        PedidoEntity segundo = repository.save(new PedidoEntity(
                "Luis", "Monitor", 1, "PENDIENTE", Instant.now(), UUID.randomUUID().toString()));

        assertThat(primero.getPedidoId()).isNotNull();
        assertThat(segundo.getPedidoId()).isGreaterThan(primero.getPedidoId());

        List<PedidoEntity> pedidos = repository.findAllByOrderByPedidoIdAsc();
        assertThat(pedidos).hasSize(2);
        assertThat(pedidos.get(0).getCliente()).isEqualTo("Ana");
        assertThat(pedidos.get(1).getCliente()).isEqualTo("Luis");
    }

    @Test
    @DisplayName("findByEstado filtra por estado del pedido")
    void filtraPorEstado() {
        repository.save(new PedidoEntity(
                "Ana", "Teclado", 2, "RESERVADO", Instant.now(), UUID.randomUUID().toString()));
        repository.save(new PedidoEntity(
                "Luis", "Monitor", 1, "PENDIENTE", Instant.now(), UUID.randomUUID().toString()));

        assertThat(repository.findByEstadoOrderByPedidoIdAsc("RESERVADO")).hasSize(1);
        assertThat(repository.findByEstadoOrderByPedidoIdAsc("PENDIENTE")).hasSize(1);
    }
}
