package ventas.pedido.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import ventas.pedido.CanalVenta;
import ventas.pedido.EstadoPedido;

/** Un pedido dentro de un listado (1.4 y 1.4b de api-ventas.md). nombreCliente va además del contrato (mockup 02). */
public record PedidoResumen(
        String pedidoId,
        CanalVenta canal,
        EstadoPedido estado,
        BigDecimal total,
        String moneda,
        OffsetDateTime fechaCreacion,
        String nombreCliente,
        /** Solo con incluirItems=true en 1.4b (pedido de G1 para F-028); si no se pide, no aparece en el JSON. */
        @JsonInclude(JsonInclude.Include.NON_NULL) List<PedidoDetalle.Item> items) {

    public PedidoResumen(String pedidoId, CanalVenta canal, EstadoPedido estado, BigDecimal total, String moneda,
                         OffsetDateTime fechaCreacion, String nombreCliente) {
        this(pedidoId, canal, estado, total, moneda, fechaCreacion, nombreCliente, null);
    }
}
