package co.edu.unicauca.saberpro.gateway.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Extrae roles de Keycloak desde {@code realm_access.roles} y {@code resource_access.<client>.roles}
 * y los traduce a autoridades {@code ROLE_<ROL>} para autorización en Spring WebFlux Security.
 */
public class KeycloakRealmRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {
    private final String clientId;

    public KeycloakRealmRoleConverter(String clientId) {
        this.clientId = clientId;
    }

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();

        Object realmAccessObj = jwt.getClaim("realm_access");
        if (realmAccessObj instanceof Map<?, ?> realmAccess) {
            extractRoles(realmAccess.get("roles"), authorities);
        }

        if (clientId != null && !clientId.isBlank()) {
            Object resourceAccessObj = jwt.getClaim("resource_access");
            if (resourceAccessObj instanceof Map<?, ?> resourceAccess) {
                Object clientObj = resourceAccess.get(clientId);
                if (clientObj instanceof Map<?, ?> clientMap) {
                    extractRoles(clientMap.get("roles"), authorities);
                }
            }
        }

        return authorities;
    }

    private void extractRoles(Object rolesObj, Set<GrantedAuthority> target) {
        if (rolesObj instanceof List<?> roles) {
            for (Object role : roles) {
                if (role instanceof String roleName && !roleName.isBlank()) {
                    String normalized = roleName.trim().toUpperCase(Locale.ROOT);
                    if (!normalized.startsWith("ROLE_")) {
                        normalized = "ROLE_" + normalized;
                    }
                    target.add(new SimpleGrantedAuthority(normalized));
                }
            }
        }
    }
}
