package gateway.gestion;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;

import reactor.core.publisher.Mono;

/**
 * Observabilidad (Hito 6): protege /actuator/prometheus con usuario y clave (Basic Auth) para que solo el
 * recolector de métricas (Prometheus de Grafana Cloud) lo lea. Credenciales en METRICAS_USUARIO y METRICAS_CLAVE
 * (variables de Render, nunca en el código). Si no están configuradas, el endpoint queda como antes.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class MetricasBasicAuthFilter implements WebFilter {

    static final String RUTA = "/actuator/prometheus";

    private final byte[] esperado;

    public MetricasBasicAuthFilter(@Value("${metricas.usuario:}") String usuario,
                                   @Value("${metricas.clave:}") String clave) {
        this.esperado = usuario == null || usuario.isBlank() || clave == null || clave.isBlank() ? null
                : ("Basic " + Base64.getEncoder().encodeToString((usuario + ":" + clave).getBytes(StandardCharsets.UTF_8)))
                        .getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (esperado == null || !RUTA.equals(exchange.getRequest().getPath().value())) {
            return chain.filter(exchange);
        }
        String cabecera = exchange.getRequest().getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (cabecera != null && MessageDigest.isEqual(esperado, cabecera.getBytes(StandardCharsets.UTF_8))) {
            return chain.filter(exchange);
        }
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        exchange.getResponse().getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"metricas\"");
        return exchange.getResponse().setComplete();
    }
}
