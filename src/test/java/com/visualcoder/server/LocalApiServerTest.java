package com.visualcoder.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalApiServerTest {

    private static LocalApiServer server;
    private static int port;
    private static String base;
    private static final HttpClient CLIENT = HttpClient.newHttpClient();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @BeforeAll
    static void startServer() throws IOException {
        port = freePort();
        server = new LocalApiServer(port);
        server.start();
        base = server.getBaseUrl();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop();
        }
    }

    static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static HttpResponse<String> post(String path, String body) throws Exception {
        return CLIENT.send(HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> get(String path) throws Exception {
        return CLIENT.send(HttpRequest.newBuilder(URI.create(base + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    @DisplayName("POST /api/login returns 200 with a token and userId for valid credentials")
    void loginSuccess() throws Exception {
        HttpResponse<String> response = post("/api/login",
                "{\"username\":\"testuser\",\"password\":\"password123\"}");
        assertEquals(200, response.statusCode());

        JsonNode json = MAPPER.readTree(response.body());
        assertEquals("mock-token-123", json.path("token").asText());
        assertEquals(101, json.path("userId").asInt());
        assertEquals("Login successful", json.path("message").asText());
    }

    @Test
    @DisplayName("POST /api/login returns 401 for invalid credentials")
    void loginUnauthorized() throws Exception {
        HttpResponse<String> response = post("/api/login",
                "{\"username\":\"testuser\",\"password\":\"wrong\"}");
        assertEquals(401, response.statusCode());
        assertTrue(response.body().contains("Invalid credentials"), response.body());
    }

    @Test
    @DisplayName("GET /api/users/{id} returns the user, or 404 when unknown")
    void userEndpoint() throws Exception {
        HttpResponse<String> ok = get("/api/users/101");
        assertEquals(200, ok.statusCode());
        JsonNode json = MAPPER.readTree(ok.body());
        assertEquals("Test User", json.path("name").asText());
        assertEquals("test@example.com", json.path("email").asText());

        assertEquals(404, get("/api/users/999").statusCode());
    }

    @Test
    @DisplayName("GET /api/orders/{userId} returns the order list, or 404 when unknown")
    void ordersEndpoint() throws Exception {
        HttpResponse<String> ok = get("/api/orders/101");
        assertEquals(200, ok.statusCode());

        JsonNode json = MAPPER.readTree(ok.body());
        assertEquals(101, json.path("userId").asInt());
        assertEquals(2, json.path("orders").size());
        assertEquals(1, json.path("orders").get(0).path("orderId").asInt());
        assertEquals("Laptop", json.path("orders").get(0).path("item").asText());
        assertEquals("Delivered", json.path("orders").get(0).path("status").asText());
        assertEquals("Keyboard", json.path("orders").get(1).path("item").asText());

        assertEquals(404, get("/api/orders/999").statusCode());
    }

    @Test
    @DisplayName("Wrong HTTP method yields 405")
    void methodNotAllowed() throws Exception {
        assertEquals(405, get("/api/login").statusCode());
    }

    @Test
    @DisplayName("Binding an occupied port fails with a clear message")
    void portAlreadyInUse() throws Exception {
        LocalApiServer duplicate = new LocalApiServer(port);
        IOException ex = assertThrows(IOException.class, duplicate::start);
        assertTrue(ex.getMessage().contains("already in use"), ex.getMessage());
        assertFalse(duplicate.isRunning());
    }

    @Test
    @DisplayName("start() is idempotent and stop() releases the port")
    void lifecycle() throws Exception {
        int otherPort = freePort();
        LocalApiServer other = new LocalApiServer(otherPort);
        try {
            other.start();
            other.start(); // no-op, must not throw or bind twice
            assertTrue(other.isRunning());
        } finally {
            other.stop();
        }
        assertFalse(other.isRunning());

        // The port is free again, so a new server can take it.
        LocalApiServer reuse = new LocalApiServer(otherPort);
        reuse.start();
        assertTrue(reuse.isRunning());
        reuse.stop();
    }
}
