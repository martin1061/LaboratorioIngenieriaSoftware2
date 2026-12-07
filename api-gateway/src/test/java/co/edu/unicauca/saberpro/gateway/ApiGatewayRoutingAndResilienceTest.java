package co.edu.unicauca.saberpro.gateway;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.security.enabled=false",
                "RATE_LIMIT_CAPACITY=3",
                "RATE_LIMIT_REFILL_TOKENS=1",
                "RATE_LIMIT_REFILL_PERIOD_SECONDS=60"
        }
)
class ApiGatewayRoutingAndResilienceTest {

    private static HttpServer mockQuestionServer;
    private static HttpServer mockValidationServer;
    private static HttpServer mockLifecycleServer;
    private static final AtomicReference<String> lastCorrelationId = new AtomicReference<>();
    private static final AtomicReference<String> lastSpoofedHeader = new AtomicReference<>("NOT_CLEARED");

    @Autowired
    private WebTestClient webTestClient;

    @DynamicPropertySource
    static void registerDownstreamServers(DynamicPropertyRegistry registry) throws IOException {
        mockQuestionServer = startServer(exchange -> {
            lastCorrelationId.set(exchange.getRequestHeaders().getFirst("X-Correlation-Id"));
            lastSpoofedHeader.set(exchange.getRequestHeaders().getFirst("X-Auth-Roles"));
            String path = exchange.getRequestURI().getPath();
            if (path.contains("fallo")) {
                writeJson(exchange, 500, "{\"error\":\"boom\"}");
                return;
            }
            writeJson(exchange, 200, "[{\"id\":\"1\",\"estado\":\"BORRADOR\"}]");
        });

        mockValidationServer = startServer(exchange ->
                writeJson(exchange, 200, "{\"valida\":true,\"errores\":[]}"));

        mockLifecycleServer = startServer(exchange ->
                writeJson(exchange, 200, "[{\"preguntaId\":\"1\",\"estado\":\"PENDIENTE_REVISION\"}]"));

        registry.add("QUESTION_SERVICE_URL", () -> "http://localhost:" + mockQuestionServer.getAddress().getPort());
        registry.add("VALIDATION_SERVICE_URL", () -> "http://localhost:" + mockValidationServer.getAddress().getPort());
        registry.add("LIFECYCLE_SERVICE_URL", () -> "http://localhost:" + mockLifecycleServer.getAddress().getPort());
    }

    @AfterAll
    static void stopServers() {
        if (mockQuestionServer != null) mockQuestionServer.stop(0);
        if (mockValidationServer != null) mockValidationServer.stop(0);
        if (mockLifecycleServer != null) mockLifecycleServer.stop(0);
    }

    @Test
    void enrutaHaciaMicroserviciosYAgregaCabecerasDeSeguridadYTrazabilidad() {
        webTestClient.get()
                .uri("/api/preguntas")
                .header("X-Auth-Roles", "ROLE_ADMIN")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().exists("X-Correlation-Id")
                .expectHeader().valueEquals("X-Content-Type-Options", "nosniff")
                .expectHeader().valueEquals("X-Frame-Options", "DENY")
                .expectBody()
                .jsonPath("$[0].estado").isEqualTo("BORRADOR");

        assertNotNull(lastCorrelationId.get());
        assertFalse(lastCorrelationId.get().isBlank());
        assertNull(lastSpoofedHeader.get(), "Las cabeceras X-Auth-* externas deben ser depuradas");

        webTestClient.get()
                .uri("/api/revisiones")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$[0].estado").isEqualTo("PENDIENTE_REVISION");
    }

    @Test
    void activaFallbackCuandoMicroservicioResponde500() {
        webTestClient.get()
                .uri("/api/preguntas/fallo")
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectBody()
                .jsonPath("$.status").isEqualTo(503)
                .jsonPath("$.service").isEqualTo("question");
    }

    @Test
    void aplicaRateLimitingCuandoSeSuperaLaCapacidad() {
        // La ruta de validaciones tiene capacidad 3 en este test
        for (int i = 0; i < 3; i++) {
            webTestClient.post()
                    .uri("/api/validaciones/preguntas")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue("{\"enunciado\":\"Test\",\"justificacion\":\"Justificacion larga\",\"opciones\":[]}")
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().exists("X-RateLimit-Remaining");
        }

        webTestClient.post()
                .uri("/api/validaciones/preguntas")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"enunciado\":\"Test\",\"justificacion\":\"Justificacion larga\",\"opciones\":[]}")
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After")
                .expectBody()
                .jsonPath("$.status").isEqualTo(429);
    }

    private static HttpServer startServer(com.sun.net.httpserver.HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", handler);
        server.start();
        return server;
    }

    private static void writeJson(com.sun.net.httpserver.HttpExchange exchange, int status, String json)
            throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
