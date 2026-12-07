package co.edu.unicauca.saberpro.gateway.filter;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Táctica de observabilidad y trazabilidad: garantiza que cada solicitud entrante cuente con un
 * {@code X-Correlation-Id} único, lo propaga a los microservicios y lo devuelve al cliente.
 */
@Component
public class CorrelationIdGlobalFilter implements GlobalFilter, Ordered {
    public static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final Logger log = LoggerFactory.getLogger(CorrelationIdGlobalFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        long startNanos = System.nanoTime();
        String incomingId = exchange.getRequest().getHeaders().getFirst(CORRELATION_HEADER);
        String correlationId = (incomingId == null || incomingId.isBlank())
                ? UUID.randomUUID().toString()
                : incomingId.trim();

        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .headers(headers -> headers.set(CORRELATION_HEADER, correlationId))
                .build();

        ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();
        mutatedExchange.getResponse().beforeCommit(() -> {
            mutatedExchange.getResponse().getHeaders().set(CORRELATION_HEADER, correlationId);
            return Mono.empty();
        });

        String method = mutatedRequest.getMethod().name();
        String path = mutatedRequest.getURI().getRawPath();

        return chain.filter(mutatedExchange).doFinally(signalType -> {
            long durationMs = (System.nanoTime() - startNanos) / 1_000_000;
            var statusCode = mutatedExchange.getResponse().getStatusCode();
            int status = statusCode != null ? statusCode.value() : 0;
            log.info("gateway request method={} path={} status={} durationMs={} correlationId={}",
                    method, path, status, durationMs, correlationId);
        });
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
