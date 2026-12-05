package postventa.compartido;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Observabilidad (Hito 6): protege /actuator/prometheus con usuario y clave (Basic Auth) para que solo el
 * recolector de métricas (Prometheus de Grafana Cloud) lo lea. Credenciales en METRICAS_USUARIO y METRICAS_CLAVE
 * (variables de Render, nunca en el código). Si no están configuradas, el endpoint queda como antes.
 */
@Component
public class MetricasBasicAuthFilter extends OncePerRequestFilter {

    static final String RUTA = "/actuator/prometheus";

    private final byte[] esperado;

    public MetricasBasicAuthFilter(@Value("${metricas.usuario:}") String usuario,
                                   @Value("${metricas.clave:}") String clave) {
        this.esperado = usuario == null || usuario.isBlank() || clave == null || clave.isBlank() ? null
                : ("Basic " + Base64.getEncoder().encodeToString((usuario + ":" + clave).getBytes(StandardCharsets.UTF_8)))
                        .getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return esperado == null || !RUTA.equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String cabecera = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (cabecera != null && MessageDigest.isEqual(esperado, cabecera.getBytes(StandardCharsets.UTF_8))) {
            chain.doFilter(request, response);
            return;
        }
        response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"metricas\"");
        response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
    }
}
