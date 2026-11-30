package com.minipedidos.pedidos.repository;

import com.minipedidos.pedidos.entity.PedidoEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Repositorio Spring Data JPA del agregado Pedido. El CRUD queda respaldado
 * por la base de datos cloud configurada en spring.datasource.
 */
@Repository
public interface PedidoRepository extends JpaRepository<PedidoEntity, Long> {

    List<PedidoEntity> findAllByOrderByPedidoIdAsc();

    List<PedidoEntity> findByEstadoOrderByPedidoIdAsc(String estado);
}
