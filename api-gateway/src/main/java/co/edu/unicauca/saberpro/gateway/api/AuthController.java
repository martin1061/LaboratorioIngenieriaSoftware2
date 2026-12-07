package co.edu.unicauca.saberpro.gateway.api;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * Expone la identidad y roles verificados desde el JWT de Keycloak para diagnostico
 * e introspeccion del cliente autenticado.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    @GetMapping("/me")
    public Mono<ResponseEntity<Map<String, Object>>> me(Mono<Authentication> authenticationMono) {
        return authenticationMono
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .map(jwtAuth -> {
                    Jwt jwt = jwtAuth.getToken();
                    String preferredUser = jwt.getClaimAsString("preferred_username");
                    List<String> roles = jwtAuth.getAuthorities().stream()
                            .map(GrantedAuthority::getAuthority)
                            .sorted()
                            .toList();

                    Map<String, Object> body = new LinkedHashMap<>();
                    body.put("authenticated", true);
                    body.put("subject", jwt.getSubject());
                    body.put("username", (preferredUser != null && !preferredUser.isBlank()) ? preferredUser : jwt.getSubject());
                    if (jwt.getClaimAsString("email") != null) {
                        body.put("email", jwt.getClaimAsString("email"));
                    }
                    if (jwt.getIssuer() != null) {
                        body.put("issuer", jwt.getIssuer().toString());
                    }
                    body.put("roles", roles);
                    return ResponseEntity.ok(body);
                })
                .defaultIfEmpty(ResponseEntity.ok(Map.of(
                        "authenticated", false,
                        "message", "Seguridad OAuth2 desactivada o sesion anonima"
                )));
    }
}
