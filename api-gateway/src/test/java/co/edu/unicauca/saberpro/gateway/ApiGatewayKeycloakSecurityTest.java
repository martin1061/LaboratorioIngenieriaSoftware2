package co.edu.unicauca.saberpro.gateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.security.enabled=true",
                "app.security.client-id=saberpro-api"
        }
)
class ApiGatewayKeycloakSecurityTest {

    private static HttpServer mockQuestionServer;
    private static final AtomicReference<String> forwardedUser = new AtomicReference<>();
    private static final AtomicReference<String> forwardedRoles = new AtomicReference<>();

    @Autowired
    private WebTestClient webTestClient;

    @MockitoBean
    private ReactiveJwtDecoder jwtDecoder;

    @DynamicPropertySource
    static void registerQuestionServer(DynamicPropertyRegistry registry) throws IOException {
        mockQuestionServer = HttpServer.create(new InetSocketAddress(0), 0);
        mockQuestionServer.createContext("/", exchange -> {
            forwardedUser.set(exchange.getRequestHeaders().getFirst("X-Auth-User"));
            forwardedRoles.set(exchange.getRequestHeaders().getFirst("X-Auth-Roles"));
            int status = "POST".equalsIgnoreCase(exchange.getRequestMethod()) ? 201 : 200;
            byte[] body = "{\"id\":\"p-1\",\"estado\":\"BORRADOR\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(body);
            }
        });
        mockQuestionServer.start();
        registry.add("QUESTION_SERVICE_URL", () -> "http://localhost:" + mockQuestionServer.getAddress().getPort());
    }

    @AfterAll
    static void stopServer() {
        if (mockQuestionServer != null) mockQuestionServer.stop(0);
    }

    @BeforeEach
    void setupTokens() {
        when(jwtDecoder.decode("token-docente")).thenReturn(Mono.just(buildJwt("doc-1", "prof.perez", List.of("docente"))));
        when(jwtDecoder.decode("token-revisor")).thenReturn(Mono.just(buildJwt("rev-1", "rev.gomez", List.of("revisor"))));
    }

    @Test
    void saludEsPublicaYSinTokenDevuelve401() {
        webTestClient.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();

        webTestClient.get()
                .uri("/api/preguntas")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody()
                .jsonPath("$.status").isEqualTo(401);
    }

    @Test
    void revisorPuedeConsultarPeroNoCrear403() {
        webTestClient.get()
                .uri("/api/preguntas")
                .header("Authorization", "Bearer token-revisor")
                .header("X-Auth-Roles", "ROLE_ADMIN") // intento de suplantación que debe ser ignorado
                .exchange()
                .expectStatus().isOk();

        assertEquals("rev.gomez", forwardedUser.get());
        assertEquals("ROLE_REVISOR", forwardedRoles.get());

        webTestClient.post()
                .uri("/api/preguntas")
                .header("Authorization", "Bearer token-revisor")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"enunciado\":\"Prueba\"}")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody()
                .jsonPath("$.status").isEqualTo(403);
    }

    @Test
    void docentePuedeCrearPreguntaYPropagaIdentidadKeycloak() {
        webTestClient.post()
                .uri("/api/preguntas")
                .header("Authorization", "Bearer token-docente")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"enunciado\":\"Prueba\"}")
                .exchange()
                .expectStatus().isCreated();

        assertEquals("prof.perez", forwardedUser.get());
        assertEquals("ROLE_DOCENTE", forwardedRoles.get());
    }

    @Test
    void endpointAuthMeRetornaIdentidadYRolesDelJwt() {
        webTestClient.get()
                .uri("/api/auth/me")
                .exchange()
                .expectStatus().isUnauthorized();

        webTestClient.get()
                .uri("/api/auth/me")
                .header("Authorization", "Bearer token-docente")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.authenticated").isEqualTo(true)
                .jsonPath("$.subject").isEqualTo("doc-1")
                .jsonPath("$.username").isEqualTo("prof.perez")
                .jsonPath("$.roles[0]").isEqualTo("ROLE_DOCENTE");
    }

    private Jwt buildJwt(String sub, String username, List<String> roles) {
        return Jwt.withTokenValue("mock-jwt-" + sub)
                .header("alg", "RS256")
                .subject(sub)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("preferred_username", username)
                .claim("realm_access", Map.of("roles", roles))
                .build();
    }
}
