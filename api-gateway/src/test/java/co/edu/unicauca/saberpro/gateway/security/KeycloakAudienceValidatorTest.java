package co.edu.unicauca.saberpro.gateway.security;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.junit.jupiter.api.Assertions.*;

class KeycloakAudienceValidatorTest {

    @Test
    void aceptaTokenConAudienciaEsperadaEnAud() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("doc-1")
                .audience(List.of("account", "saberpro-api"))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        KeycloakAudienceValidator validator = new KeycloakAudienceValidator("saberpro-api");
        OAuth2TokenValidatorResult result = validator.validate(jwt);
        assertFalse(result.hasErrors());
    }

    @Test
    void aceptaTokenConClienteEsperadoEnAzp() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("doc-1")
                .claim("azp", "saberpro-api")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        KeycloakAudienceValidator validator = new KeycloakAudienceValidator("saberpro-api");
        OAuth2TokenValidatorResult result = validator.validate(jwt);
        assertFalse(result.hasErrors());
    }

    @Test
    void rechazaTokenConAudienciaDistinta() {
        Jwt jwt = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("doc-1")
                .audience(List.of("otro-cliente"))
                .claim("azp", "otro-cliente")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .build();

        KeycloakAudienceValidator validator = new KeycloakAudienceValidator("saberpro-api");
        OAuth2TokenValidatorResult result = validator.validate(jwt);
        assertTrue(result.hasErrors());
    }
}
