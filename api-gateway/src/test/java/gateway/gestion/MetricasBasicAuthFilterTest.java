package gateway.gestion;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import reactor.core.publisher.Mono;

class MetricasBasicAuthFilterTest {

    private static HttpStatus llamar(MetricasBasicAuthFilter filtro, String ruta, String auth) {
        MockServerHttpRequest.BaseBuilder<?> req = MockServerHttpRequest.get(ruta);
        if (auth != null) {
            req.header("Authorization", auth);
        }
        MockServerWebExchange ex = MockServerWebExchange.from(req);
        filtro.filter(ex, e -> {
            e.getResponse().setStatusCode(HttpStatus.OK);
            return Mono.empty();
        }).block();
        return (HttpStatus) ex.getResponse().getStatusCode();
    }

    @Test
    void protegeSoloPrometheusConBasicAuth() {
        MetricasBasicAuthFilter filtro = new MetricasBasicAuthFilter("grafana", "secreto");
        String ok = "Basic " + Base64.getEncoder().encodeToString("grafana:secreto".getBytes(StandardCharsets.UTF_8));
        assertThat(llamar(filtro, "/actuator/prometheus", null)).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(llamar(filtro, "/actuator/prometheus", "Basic eDp5")).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(llamar(filtro, "/actuator/prometheus", ok)).isEqualTo(HttpStatus.OK);
        assertThat(llamar(filtro, "/actuator/health", null)).isEqualTo(HttpStatus.OK);
        assertThat(llamar(new MetricasBasicAuthFilter("", ""), "/actuator/prometheus", null)).isEqualTo(HttpStatus.OK);
    }
}
