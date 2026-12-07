package co.edu.unicauca.saberpro.gateway.api;

import co.edu.unicauca.saberpro.gateway.filter.CorrelationIdGlobalFilter;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Controlador de respaldo (Fallback) invocado por el Circuit Breaker cuando un microservicio
 * destino no responde, supera el timeout o presenta fallas repetidas.
 */
@RestController
@RequestMapping("/fallback")
public class FallbackController {

    @RequestMapping("/{service}")
    public Mono<ResponseEntity<Map<String, Object>>> fallback(
            @PathVariable String service,
            ServerWebExchange exchange) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.SERVICE_UNAVAILABLE.value());
        body.put("error", "Servicio temporalmente no disponible");
        body.put("service", service);
        body.put("message", "El Circuit Breaker del API Gateway activó la respuesta de respaldo para " + service + ".");
        String correlationId = exchange.getRequest().getHeaders().getFirst(CorrelationIdGlobalFilter.CORRELATION_HEADER);
        if (correlationId != null) {
            body.put("correlationId", correlationId);
        }
        return Mono.just(ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(body));
    }
}
