package com.minipedidos.common.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * DTO de entrada para la creación de un pedido.
 * La validación se realiza en el borde (controller) antes de publicar eventos.
 */
public class PedidoRequest {

    @NotBlank(message = "El nombre del cliente es obligatorio")
    @Size(max = 80, message = "El nombre del cliente no puede superar 80 caracteres")
    private String cliente;

    @NotBlank(message = "El producto es obligatorio")
    @Size(max = 120, message = "El producto no puede superar 120 caracteres")
    private String producto;

    @Min(value = 1, message = "La cantidad debe ser mayor o igual a 1")
    private int cantidad;

    public PedidoRequest() {
    }

    public PedidoRequest(String cliente, String producto, int cantidad) {
        this.cliente = cliente;
        this.producto = producto;
        this.cantidad = cantidad;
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

    public int getCantidad() {
        return cantidad;
    }

    public void setCantidad(int cantidad) {
        this.cantidad = cantidad;
    }
}
