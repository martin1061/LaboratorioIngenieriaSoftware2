package co.edu.unicauca.saberpro.gateway.security;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.junit.jupiter.api.Assertions.*;

class KeycloakRealmRoleConverterTest {

    @Test
    void extraeRolesDeRealmYClienteNormalizados() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("user-123")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("realm_access", Map.of("roles", List.of("docente", "offline_access")))
                .claim("resource_access", Map.of("saberpro-api", Map.of("roles", List.of("ROLE_REVISOR", "admin"))))
                .build();

        KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter("saberpro-api");
        Set<String> authorities = converter.convert(jwt).stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());

        assertTrue(authorities.contains("ROLE_DOCENTE"));
        assertTrue(authorities.contains("ROLE_REVISOR"));
        assertTrue(authorities.contains("ROLE_ADMIN"));
        assertTrue(authorities.contains("ROLE_OFFLINE_ACCESS"));
    }

    @Test
    void retornaVacioCuandoNoExistenClaimsDeRoles() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("user-456")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter("saberpro-api");
        assertTrue(converter.convert(jwt).isEmpty());
    }
}
