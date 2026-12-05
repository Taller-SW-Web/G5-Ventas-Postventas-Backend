package ventas.compartido;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class MetricasBasicAuthFilterTest {

    private static String basic(String u, String c) {
        return "Basic " + Base64.getEncoder().encodeToString((u + ":" + c).getBytes(StandardCharsets.UTF_8));
    }

    private static MockHttpServletResponse llamar(MetricasBasicAuthFilter filtro, String ruta, String auth) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", ruta);
        if (auth != null) {
            req.addHeader("Authorization", auth);
        }
        MockHttpServletResponse res = new MockHttpServletResponse();
        filtro.doFilter(req, res, new MockFilterChain());
        return res;
    }

    @Test
    void sinCredencialesOConClaveIncorrectaResponde401() throws Exception {
        MetricasBasicAuthFilter filtro = new MetricasBasicAuthFilter("grafana", "secreto");
        MockHttpServletResponse sin = llamar(filtro, "/actuator/prometheus", null);
        assertThat(sin.getStatus()).isEqualTo(401);
        assertThat(sin.getHeader("WWW-Authenticate")).startsWith("Basic");
        assertThat(llamar(filtro, "/actuator/prometheus", basic("grafana", "otra")).getStatus()).isEqualTo(401);
    }

    @Test
    void conCredencialesCorrectasDejaPasar() throws Exception {
        MetricasBasicAuthFilter filtro = new MetricasBasicAuthFilter("grafana", "secreto");
        assertThat(llamar(filtro, "/actuator/prometheus", basic("grafana", "secreto")).getStatus()).isEqualTo(200);
    }

    @Test
    void noTocaOtrasRutasNiActuaSinConfiguracion() throws Exception {
        MetricasBasicAuthFilter filtro = new MetricasBasicAuthFilter("grafana", "secreto");
        assertThat(llamar(filtro, "/actuator/health", null).getStatus()).isEqualTo(200);
        assertThat(llamar(new MetricasBasicAuthFilter("", ""), "/actuator/prometheus", null).getStatus()).isEqualTo(200);
    }
}
