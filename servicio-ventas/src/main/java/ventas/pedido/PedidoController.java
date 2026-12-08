package ventas.pedido;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ventas.pedido.dto.CrearPedidoRequest;
import ventas.pedido.dto.CrearPedidoResponse;
import ventas.pedido.dto.DespachoPedidoResponse;
import ventas.pedido.dto.EntregaPickupRequest;
import ventas.pedido.dto.EntregaPickupResponse;
import ventas.pedido.dto.KpisVentasResponse;
import ventas.pedido.dto.ListadoPedidosResponse;
import ventas.pedido.dto.MisPedidosResponse;
import ventas.pedido.dto.NotificacionPagoRequest;
import ventas.pedido.dto.NotificacionPagoResponse;
import ventas.pedido.dto.PedidoDetalle;
import ventas.pedido.dto.PedidoPickupResponse;

@RestController
@RequestMapping("/api/v1/pedidos")
public class PedidoController {

    private final PedidoService pedidoService;
    private final CrearPedidoService crearPedidoService;
    private final NotificacionPagoService notificacionPagoService;
    private final ConsultarPedidoService consultarPedidoService;
    private final DespachoPedidoService despachoPedidoService;
    private final PickupPedidoService pickupPedidoService;
    private final boolean seguridadHabilitada;
    private final UUID clientePrueba;

    public PedidoController(PedidoService pedidoService,
                            CrearPedidoService crearPedidoService,
                            NotificacionPagoService notificacionPagoService,
                            ConsultarPedidoService consultarPedidoService,
                            DespachoPedidoService despachoPedidoService,
                            PickupPedidoService pickupPedidoService,
                            @Value("${seguridad.habilitada:true}") boolean seguridadHabilitada,
                            @Value("${seguridad.cliente-prueba:11111111-1111-1111-1111-111111111111}") UUID clientePrueba) {
        this.pedidoService = pedidoService;
        this.crearPedidoService = crearPedidoService;
        this.notificacionPagoService = notificacionPagoService;
        this.consultarPedidoService = consultarPedidoService;
        this.despachoPedidoService = despachoPedidoService;
        this.pickupPedidoService = pickupPedidoService;
        this.seguridadHabilitada = seguridadHabilitada;
        this.clientePrueba = clientePrueba;
    }

    /**
     * 1.1 Crear pedido. Token de servicio con scope ventas:pedidos:crear (lo exige SecurityConfig).
     * 201 si se registró; 200 con el mismo pedido si la Idempotency-Key ya se usó con el mismo cuerpo.
     */
    @PostMapping
    public ResponseEntity<CrearPedidoResponse> crear(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CrearPedidoRequest solicitud) {
        if (seguridadHabilitada) {
            verificarCanal(jwt, solicitud.canal());
        }
        String clientIdCanal = seguridadHabilitada ? jwt.getSubject() : null;
        CrearPedidoService.Resultado r = crearPedidoService.crear(idempotencyKey, solicitud, clientIdCanal);
        if (!r.creado()) {
            return ResponseEntity.ok(r.pedido());
        }
        return ResponseEntity.created(URI.create("/api/v1/pedidos/" + r.pedido().pedidoId())).body(r.pedido());
    }

    /**
     * El canal del pedido debe ser el del cliente que llama (su client_id, que llega como sub del token de servicio).
     * Sin esto, un token de Marketplace podría crear un pedido RETAIL, que nace PAGADO sin cobro.
     */
    private void verificarCanal(Jwt jwt, CanalVenta canal) {
        if (jwt == null || !"servicio".equals(jwt.getClaimAsString("tipo"))) {
            throw new AccessDeniedException("Solo un token de servicio puede crear pedidos");
        }
        Optional<CanalVenta> permitido = canalDelServicio(jwt.getSubject());
        if (permitido.isEmpty() || permitido.get() != canal) {
            throw new AccessDeniedException("El cliente no puede crear pedidos de ese canal");
        }
    }

    /** Canal que cada cliente de servicio puede usar al crear pedidos (acuerdo G7, A10). */
    static Optional<CanalVenta> canalDelServicio(String clientId) {
        if (clientId == null) {
            return Optional.empty();
        }
        return switch (clientId) {
            case "modulo-marketplace" -> Optional.of(CanalVenta.MARKETPLACE);
            case "modulo-chatbot" -> Optional.of(CanalVenta.CHATBOT);
            case "modulo-retail" -> Optional.of(CanalVenta.RETAIL);
            default -> Optional.empty();
        };
    }

    /**
     * 1.2 Notificación de pago. Token de servicio con scope ventas:pagos:webhook (pasarela o chatbot).
     * Siempre 200 si se aplicó o si es un reintento de la misma transacción.
     */
    @PostMapping("/{pedidoId}/pagos/notificacion")
    public ResponseEntity<NotificacionPagoResponse> notificarPago(
            @PathVariable String pedidoId,
            @Valid @RequestBody NotificacionPagoRequest notificacion) {
        return ResponseEntity.ok(notificacionPagoService.procesar(pedidoId, notificacion));
    }

    /**
     * 1.4b Listar mis pedidos (acuerdo H-03). Requiere token de usuario con rol CLIENTE
     * (lo exige SecurityConfig). La identidad sale del claim sub; no se acepta clienteId en la URL.
     */
    @GetMapping("/me")
    public ResponseEntity<MisPedidosResponse> misPedidos(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) EstadoPedido estado,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(defaultValue = "false") boolean incluirItems) {
        UUID cliente = clienteDelToken(jwt);
        return ResponseEntity.ok(incluirItems
                ? pedidoService.listarMios(cliente, estado, desde, hasta, page, pageSize, true)
                : pedidoService.listarMios(cliente, estado, desde, hasta, page, pageSize));
    }

    /**
     * 1.3 Consultar pedido. Cliente (solo sus pedidos), Gestor, M2 o Retail con scope ventas:pedidos:consultar
     * (lo exige SecurityConfig). La titularidad del cliente se valida contra el claim sub. Retail (modulo-retail)
     * solo ve sus pedidos: canal RETAIL o con retiro en tienda; los demás responden 404.
     */
    @GetMapping("/{pedidoId}")
    public ResponseEntity<PedidoDetalle> consultar(@PathVariable String pedidoId,
                                                   @AuthenticationPrincipal Jwt jwt,
                                                   Authentication autenticacion) {
        return ResponseEntity.ok(consultarPedidoService.consultar(pedidoId, soloCliente(jwt, autenticacion),
                esRetail(jwt)));
    }

    /** Token de servicio de Retail (G4). */
    static boolean esRetail(Jwt jwt) {
        return jwt != null && "servicio".equals(jwt.getClaimAsString("tipo")) && "modulo-retail".equals(jwt.getSubject());
    }

    /**
     * 1.4 Listar pedidos (Gestor, rol ADMIN_VENTAS, lo exige SecurityConfig). Sin clienteId lista todos.
     * 1.4c: con token de servicio y scope ventas:pedidos:buscar-documento (Retail) es una búsqueda acotada.
     * canal, buscar y orden van además del contrato (bandeja del mockup 02).
     */
    @GetMapping
    public ResponseEntity<ListadoPedidosResponse> listar(
            @RequestParam(required = false) UUID clienteId,
            @RequestParam(required = false) EstadoPedido estado,
            @RequestParam(required = false) CanalVenta canal,
            @RequestParam(required = false) String buscar,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) PedidosFiltro.Orden orden,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "10") int tamano,
            @AuthenticationPrincipal Jwt jwt) {
        if (esServicio(jwt)) {
            // 1.4c: Retail (scope ventas:pedidos:buscar-documento) busca por DNI/RUC o código, solo sus pedidos
            return ResponseEntity.ok(pedidoService.buscarParaTienda(buscar, estado, desde, hasta, orden, pagina, tamano));
        }
        return ResponseEntity.ok(pedidoService.listar(clienteId, estado, canal, buscar, desde, hasta, orden,
                pagina, tamano));
    }

    /** Token de servicio (client_credentials de G7); los tokens de usuario traen tipo "acceso". */
    static boolean esServicio(Jwt jwt) {
        return jwt != null && "servicio".equals(jwt.getClaimAsString("tipo"));
    }

    /** 1.14 KPIs de ventas del Dashboard (Gestor, rol ADMIN_VENTAS, lo exige SecurityConfig). desde y hasta obligatorios. */
    @GetMapping("/kpis")
    public ResponseEntity<KpisVentasResponse> kpis(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) CanalVenta canal) {
        return ResponseEntity.ok(pedidoService.kpis(desde, hasta, canal));
    }

    /**
     * 1.15 Listar pedidos pickup para retiro en tienda física (Retail / Gestor).
     * Requiere rol ADMIN_VENTAS o scope ventas:pedidos:consultar (SecurityConfig).
     */
    @GetMapping("/pickup")
    public ResponseEntity<List<PedidoPickupResponse>> listarPickup(@RequestParam String tiendaId) {
        return ResponseEntity.ok(pickupPedidoService.listarPendientes(tiendaId));
    }

    /**
     * 1.16 Confirmar entrega física de pedido pickup en tienda física (RF-19).
     * Requiere rol ADMIN_VENTAS o scope ventas:pedidos:estado (SecurityConfig).
     */
    @PostMapping("/{pedidoId}/entrega-pickup")
    public ResponseEntity<EntregaPickupResponse> entregarPickup(
            @PathVariable String pedidoId,
            @Valid @RequestBody EntregaPickupRequest solicitud) {
        return ResponseEntity.ok(pickupPedidoService.entregar(pedidoId, solicitud));
    }

    /** Botón del Gestor "Iniciar preparación": PAGADO -> EN_PREPARACION. Rol ADMIN_VENTAS (SecurityConfig). */
    @PostMapping("/{pedidoId}/preparacion")
    public ResponseEntity<DespachoPedidoResponse> iniciarPreparacion(@PathVariable String pedidoId) {
        return ResponseEntity.ok(despachoPedidoService.iniciarPreparacion(pedidoId));
    }

    /** Botón del Gestor "Paquete sellado": crea el despacho en G2 (contrato 7.1). Rol ADMIN_VENTAS (SecurityConfig). */
    @PostMapping("/{pedidoId}/despacho")
    public ResponseEntity<DespachoPedidoResponse> paqueteSellado(@PathVariable String pedidoId) {
        return ResponseEntity.ok(despachoPedidoService.paqueteSellado(pedidoId));
    }

    /**
     * Solo un token de usuario CLIENTE (sin rol de Gestor) queda limitado a sus pedidos.
     * Gestor, token de servicio de M2 y seguridad apagada ven cualquier pedido.
     */
    static Optional<UUID> soloCliente(Jwt jwt, Authentication autenticacion) {
        if (jwt == null || autenticacion == null) {
            return Optional.empty();
        }
        boolean cliente = false;
        for (GrantedAuthority a : autenticacion.getAuthorities()) {
            switch (a.getAuthority()) {
                case "ROLE_ADMIN_VENTAS", "SCOPE_ventas:pedidos:consultar" -> { return Optional.empty(); }
                case "ROLE_CLIENTE" -> cliente = true;
                default -> { }
            }
        }
        return cliente ? Optional.of(UUID.fromString(jwt.getSubject())) : Optional.empty();
    }

    /** Con seguridad apagada (solo local) usa el cliente de prueba de Seguridad (kit §6). */
    private UUID clienteDelToken(Jwt jwt) {
        if (jwt != null) {
            return UUID.fromString(jwt.getSubject());
        }
        if (!seguridadHabilitada) {
            return clientePrueba;
        }
        throw new IllegalStateException("Petición autenticada sin JWT");
    }
}
