package co.edu.unicauca.saberpro.gateway.security;

import java.util.List;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Valida que el token JWT emitido por Keycloak este destinado al cliente esperado,
 * verificando el claim {@code aud} o {@code azp} (authorized party).
 */
public class KeycloakAudienceValidator implements OAuth2TokenValidator<Jwt> {

    private final String expectedAudience;

    public KeycloakAudienceValidator(String expectedAudience) {
        this.expectedAudience = expectedAudience;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt token) {
        if (expectedAudience == null || expectedAudience.isBlank()) {
            return OAuth2TokenValidatorResult.success();
        }

        List<String> audiences = token.getAudience();
        if (audiences != null && audiences.contains(expectedAudience)) {
            return OAuth2TokenValidatorResult.success();
        }

        String authorizedParty = token.getClaimAsString("azp");
        if (expectedAudience.equals(authorizedParty)) {
            return OAuth2TokenValidatorResult.success();
        }

        OAuth2Error error = new OAuth2Error(
                "invalid_token",
                "El token JWT no contiene la audiencia esperada: " + expectedAudience,
                null);
        return OAuth2TokenValidatorResult.failure(error);
    }
}
