package com.minipedidos.pedidos.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Entidad JPA que representa un pedido persistido en la base de datos cloud
 * (PostgreSQL en RDS o en una instancia EC2). Reemplaza el almacenamiento en
 * memoria que se usaba solo para la demo.
 */
@Entity
@Table(name = "pedidos", indexes = {
        @Index(name = "idx_pedidos_cliente", columnList = "cliente"),
        @Index(name = "idx_pedidos_estado", columnList = "estado")
})
public class PedidoEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long pedidoId;

    @Column(nullable = false, length = 120)
    private String cliente;

    @Column(nullable = false, length = 120)
    private String producto;

    @Column(nullable = false)
    private Integer cantidad;

    @Column(nullable = false, length = 30)
    private String estado;

    @Column(nullable = false)
    private Instant timestamp;

    @Column(name = "correlation_id", nullable = false, length = 64, unique = true)
    private String correlationId;

    public PedidoEntity() {
    }

    public PedidoEntity(String cliente, String producto, Integer cantidad,
                        String estado, Instant timestamp, String correlationId) {
        this.cliente = cliente;
        this.producto = producto;
        this.cantidad = cantidad;
        this.estado = estado;
        this.timestamp = timestamp;
        this.correlationId = correlationId;
    }

    public Long getPedidoId() {
        return pedidoId;
    }

    public void setPedidoId(Long pedidoId) {
        this.pedidoId = pedidoId;
    }

    public String getCliente() {
        return cliente;
    }

    public void setCliente(String cliente) {
        this.cliente = cliente;
    }

    public String getProducto() {
        return producto;
    }

    public void setProducto(String producto) {
        this.producto = producto;
    }

    public Integer getCantidad() {
        return cantidad;
    }

    public void setCantidad(Integer cantidad) {
        this.cantidad = cantidad;
    }

    public String getEstado() {
        return estado;
    }

    public void setEstado(String estado) {
        this.estado = estado;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }
}
