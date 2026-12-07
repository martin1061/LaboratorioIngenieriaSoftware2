package co.edu.unicauca.saberpro.gateway.filter;

import java.util.stream.Collectors;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Táctica de integridad y anti-suplantación: elimina cabeceras {@code X-Auth-*} enviadas por
 * clientes externos y, cuando existe un JWT validado por Keycloak, propaga la identidad y roles
 * verificados hacia los microservicios internos.
 */
@Component
public class AuthHeaderPropagationFilter implements GlobalFilter, Ordered {
    public static final String HEADER_SUBJECT = "X-Auth-Subject";
    public static final String HEADER_USER = "X-Auth-User";
    public static final String HEADER_ROLES = "X-Auth-Roles";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest sanitized = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(HEADER_SUBJECT);
                    headers.remove(HEADER_USER);
                    headers.remove(HEADER_ROLES);
                })
                .build();
        ServerWebExchange cleanExchange = exchange.mutate().request(sanitized).build();

        return ReactiveSecurityContextHolder.getContext()
                .map(ctx -> ctx.getAuthentication())
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(jwtAuth -> {
                    String subject = jwtAuth.getToken().getSubject();
                    String preferredUser = jwtAuth.getToken().getClaimAsString("preferred_username");
                    String user = (preferredUser != null && !preferredUser.isBlank()) ? preferredUser : subject;
                    String roles = jwtAuth.getAuthorities().stream()
                            .map(GrantedAuthority::getAuthority)
                            .sorted()
                            .collect(Collectors.joining(","));

                    ServerHttpRequest enriched = cleanExchange.getRequest().mutate()
                            .headers(headers -> {
                                if (subject != null) {
                                    headers.set(HEADER_SUBJECT, subject);
                                }
                                if (user != null) {
                                    headers.set(HEADER_USER, user);
                                }
                                if (!roles.isBlank()) {
                                    headers.set(HEADER_ROLES, roles);
                                }
                            })
                            .build();
                    return cleanExchange.mutate().request(enriched).build();
                })
                .defaultIfEmpty(cleanExchange)
                .flatMap(chain::filter);
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 20;
    }
}
