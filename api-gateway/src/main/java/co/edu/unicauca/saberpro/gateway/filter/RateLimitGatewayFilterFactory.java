package co.edu.unicauca.saberpro.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.cloud.gateway.filter.GatewayFilter;
import org.springframework.cloud.gateway.filter.factory.AbstractGatewayFilterFactory;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Filtro Token Bucket para limitación de tasa (Rate Limiting) por ruta y cliente.
 * Mitiga picos de tráfico y denegación de servicio sin requerir Redis en despliegues pequeños.
 */
@Component
public class RateLimitGatewayFilterFactory extends AbstractGatewayFilterFactory<RateLimitGatewayFilterFactory.Config> {

    private final ObjectMapper objectMapper;
    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public RateLimitGatewayFilterFactory(ObjectMapper objectMapper) {
        super(Config.class);
        this.objectMapper = objectMapper;
    }

    @Override
    public GatewayFilter apply(Config config) {
        return (exchange, chain) -> {
            Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
            String routeId = route != null ? route.getId() : "default";

            return exchange.getPrincipal()
                    .map(principal -> "user:" + principal.getName())
                    .defaultIfEmpty("ip:" + resolveClientIp(exchange))
                    .flatMap(clientKey -> {
                        String bucketKey = routeId + "|" + clientKey;
                        TokenBucket bucket = buckets.computeIfAbsent(bucketKey,
                                k -> new TokenBucket(config.getCapacity(), config.getRefillTokens(), config.getRefillPeriodSeconds()));

                        TokenBucket.ConsumptionResult result = bucket.tryConsume();
                        exchange.getResponse().getHeaders().set("X-RateLimit-Limit", String.valueOf(config.getCapacity()));
                        exchange.getResponse().getHeaders().set("X-RateLimit-Remaining", String.valueOf(result.remaining()));

                        if (result.allowed()) {
                            return chain.filter(exchange);
                        }
                        return rejectTooManyRequests(exchange, result.retryAfterSeconds());
                    });
        };
    }

    private String resolveClientIp(ServerWebExchange exchange) {
        String forwarded = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        return remote != null && remote.getAddress() != null ? remote.getAddress().getHostAddress() : "unknown";
    }

    private Mono<Void> rejectTooManyRequests(ServerWebExchange exchange, long retryAfterSeconds) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set("Retry-After", String.valueOf(Math.max(1L, retryAfterSeconds)));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", HttpStatus.TOO_MANY_REQUESTS.value());
        body.put("error", "Límite de peticiones excedido");
        body.put("message", "Has superado el máximo de solicitudes permitidas. Intenta nuevamente en unos segundos.");
        body.put("path", exchange.getRequest().getPath().value());
        String correlationId = exchange.getRequest().getHeaders().getFirst(CorrelationIdGlobalFilter.CORRELATION_HEADER);
        if (correlationId != null) {
            body.put("correlationId", correlationId);
        }

        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            bytes = "{\"status\":429,\"error\":\"Too Many Requests\"}".getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    public static class Config {
        private int capacity = 60;
        private int refillTokens = 60;
        private int refillPeriodSeconds = 60;

        public int getCapacity() {
            return capacity;
        }

        public void setCapacity(int capacity) {
            this.capacity = Math.max(1, capacity);
        }

        public int getRefillTokens() {
            return refillTokens;
        }

        public void setRefillTokens(int refillTokens) {
            this.refillTokens = Math.max(1, refillTokens);
        }

        public int getRefillPeriodSeconds() {
            return refillPeriodSeconds;
        }

        public void setRefillPeriodSeconds(int refillPeriodSeconds) {
            this.refillPeriodSeconds = Math.max(1, refillPeriodSeconds);
        }
    }

    static final class TokenBucket {
        private final int capacity;
        private final int refillTokens;
        private final long refillPeriodNanos;
        private double tokens;
        private long lastRefillNanos;

        TokenBucket(int capacity, int refillTokens, int refillPeriodSeconds) {
            this.capacity = capacity;
            this.refillTokens = refillTokens;
            this.refillPeriodNanos = Math.max(1L, refillPeriodSeconds) * 1_000_000_000L;
            this.tokens = capacity;
            this.lastRefillNanos = System.nanoTime();
        }

        synchronized ConsumptionResult tryConsume() {
            refill();
            if (tokens >= 1.0d) {
                tokens -= 1.0d;
                return new ConsumptionResult(true, (long) Math.floor(tokens), 0L);
            }
            double tokensNeeded = 1.0d - tokens;
            double nanosPerToken = (double) refillPeriodNanos / refillTokens;
            long retrySeconds = Math.max(1L, (long) Math.ceil((tokensNeeded * nanosPerToken) / 1_000_000_000.0d));
            return new ConsumptionResult(false, 0L, retrySeconds);
        }

        private void refill() {
            long now = System.nanoTime();
            long elapsed = now - lastRefillNanos;
            if (elapsed > 0) {
                double added = ((double) elapsed / refillPeriodNanos) * refillTokens;
                if (added > 0.0d) {
                    tokens = Math.min(capacity, tokens + added);
                    lastRefillNanos = now;
                }
            }
        }

        record ConsumptionResult(boolean allowed, long remaining, long retryAfterSeconds) {}
    }
}
