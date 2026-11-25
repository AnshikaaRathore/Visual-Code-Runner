package com.visualcoder.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.BindException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Lightweight local test API built on the JDK {@link HttpServer}.
 *
 * <p>It exists so the application can be demonstrated end to end without depending on an
 * external service. The data is fixed demo data; no production system is involved.
 *
 * <h3>Endpoints</h3>
 * <pre>
 * POST /api/login            {"username":"testuser","password":"password123"}
 *                            200 {"token":"mock-token-123","userId":101,"message":"Login successful"}
 *                            401 {"error":"Invalid credentials", ...}
 * GET  /api/users/{id}       200 {"userId":101,"name":"Test User","email":"test@example.com"}
 *                            404 when the user does not exist
 * GET  /api/orders/{userId}  200 {"userId":101,"orders":[...]}
 *                            404 when the user does not exist
 * GET  /api/health           200 {"status":"UP","port":8080}
 * </pre>
 *
 * The server is single-instance per object and safe to start/stop repeatedly.
 */
public class LocalApiServer {

    public static final int DEFAULT_PORT = 8080;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** Demo users keyed by id. */
    private static final Map<Integer, Map<String, Object>> USERS = Map.of(
            101, orderedMap("userId", 101, "name", "Test User", "email", "test@example.com"),
            102, orderedMap("userId", 102, "name", "Second User", "email", "second@example.com")
    );

    /** Demo credentials: username -> password, and username -> userId. */
    private static final Map<String, String> CREDENTIALS = Map.of(
            "testuser", "password123",
            "seconduser", "password456"
    );
    private static final Map<String, Integer> USER_IDS = Map.of(
            "testuser", 101,
            "seconduser", 102
    );

    private final int port;
    private HttpServer server;
    private ExecutorService executor;

    public LocalApiServer() {
        this(DEFAULT_PORT);
    }

    public LocalApiServer(int port) {
        this.port = port;
    }

    public int getPort() {
        return port;
    }

    public String getBaseUrl() {
        return "http://localhost:" + port;
    }

    public synchronized boolean isRunning() {
        return server != null;
    }

    /**
     * Starts the server. Calling it while already running is a no-op, so the UI cannot
     * accidentally bind two instances to the same port.
     *
     * @throws IOException with a clear message when the port is already occupied
     */
    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }
        try {
            server = HttpServer.create(new InetSocketAddress("localhost", port), 0);
        } catch (BindException ex) {
            server = null;
            throw new IOException("Port " + port + " is already in use. Stop the process using it, "
                    + "or start the Local Test API on a different port.", ex);
        }

        AtomicInteger threadCounter = new AtomicInteger(1);
        executor = Executors.newFixedThreadPool(4, runnable -> {
            Thread t = new Thread(runnable, "LocalApiServer-" + threadCounter.getAndIncrement());
            t.setDaemon(true);
            return t;
        });

        server.setExecutor(executor);
        server.createContext("/api/login", new LoginHandler());
        server.createContext("/api/users", new UsersHandler());
        server.createContext("/api/orders", new OrdersHandler());
        server.createContext("/api/health", new HealthHandler());
        server.start();
    }

    /** Stops the server and releases the port. Safe to call when not running. */
    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            try {
                executor.awaitTermination(1, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            executor = null;
        }
    }

    // ------------------------------------------------------------------
    // Handlers
    // ------------------------------------------------------------------

    /** POST /api/login */
    private static class LoginHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendJson(exchange, 405, orderedMap(
                            "error", "Method Not Allowed",
                            "message", "POST /api/login expects POST, received " + exchange.getRequestMethod()));
                    return;
                }

                String body = readBody(exchange);
                String username;
                String password;
                try {
                    JsonNode json = MAPPER.readTree(body == null || body.isBlank() ? "{}" : body);
                    username = json.path("username").asText("");
                    password = json.path("password").asText("");
                } catch (IOException ex) {
                    sendJson(exchange, 400, orderedMap(
                            "error", "Bad Request",
                            "message", "Request body is not valid JSON."));
                    return;
                }

                String expectedPassword = CREDENTIALS.get(username);
                if (expectedPassword == null || !expectedPassword.equals(password)) {
                    sendJson(exchange, 401, orderedMap(
                            "error", "Invalid credentials",
                            "message", "Unknown username or wrong password."));
                    return;
                }

                int userId = USER_IDS.get(username);
                sendJson(exchange, 200, orderedMap(
                        "token", "mock-token-123",
                        "userId", userId,
                        "message", "Login successful"));
            } finally {
                exchange.close();
            }
        }
    }

    /** GET /api/users/{id} */
    private static class UsersHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendJson(exchange, 405, orderedMap(
                            "error", "Method Not Allowed",
                            "message", "GET /api/users/{id} expects GET, received " + exchange.getRequestMethod()));
                    return;
                }

                Integer id = parseTrailingId(exchange.getRequestURI().getPath(), "/api/users");
                if (id == null) {
                    sendJson(exchange, 400, orderedMap(
                            "error", "Bad Request",
                            "message", "Expected a numeric user id, for example /api/users/101"));
                    return;
                }

                Map<String, Object> user = USERS.get(id);
                if (user == null) {
                    sendJson(exchange, 404, orderedMap(
                            "error", "Not Found",
                            "message", "No user with id " + id));
                    return;
                }
                sendJson(exchange, 200, user);
            } finally {
                exchange.close();
            }
        }
    }

    /** GET /api/orders/{userId} */
    private static class OrdersHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
                    sendJson(exchange, 405, orderedMap(
                            "error", "Method Not Allowed",
                            "message", "GET /api/orders/{userId} expects GET, received " + exchange.getRequestMethod()));
                    return;
                }

                Integer userId = parseTrailingId(exchange.getRequestURI().getPath(), "/api/orders");
                if (userId == null) {
                    sendJson(exchange, 400, orderedMap(
                            "error", "Bad Request",
                            "message", "Expected a numeric user id, for example /api/orders/101"));
                    return;
                }
                if (!USERS.containsKey(userId)) {
                    sendJson(exchange, 404, orderedMap(
                            "error", "Not Found",
                            "message", "No user with id " + userId));
                    return;
                }

                sendJson(exchange, 200, orderedMap(
                        "userId", userId,
                        "orders", ordersFor(userId)));
            } finally {
                exchange.close();
            }
        }

        private List<Map<String, Object>> ordersFor(int userId) {
            if (userId == 101) {
                return List.of(
                        orderedMap("orderId", 1, "item", "Laptop", "status", "Delivered"),
                        orderedMap("orderId", 2, "item", "Keyboard", "status", "Processing"));
            }
            return List.of(
                    orderedMap("orderId", 3, "item", "Monitor", "status", "Shipped"));
        }
    }

    /** GET /api/health - used by the UI to confirm the server is reachable. */
    private class HealthHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                sendJson(exchange, 200, orderedMap("status", "UP", "port", port));
            } finally {
                exchange.close();
            }
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream in = exchange.getRequestBody()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Extracts the numeric segment after {@code prefix}, or null when absent/not numeric. */
    private static Integer parseTrailingId(String path, String prefix) {
        if (path == null || !path.startsWith(prefix)) {
            return null;
        }
        String remainder = path.substring(prefix.length());
        while (remainder.startsWith("/")) {
            remainder = remainder.substring(1);
        }
        while (remainder.endsWith("/")) {
            remainder = remainder.substring(0, remainder.length() - 1);
        }
        if (remainder.isEmpty()) {
            return null;
        }
        try {
            return Integer.parseInt(remainder);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static void sendJson(HttpExchange exchange, int status, Object payload) throws IOException {
        byte[] bytes = MAPPER.writerWithDefaultPrettyPrinter()
                .writeValueAsString(payload)
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    /** Small helper that keeps JSON field order stable and readable. */
    private static Map<String, Object> orderedMap(Object... keyValuePairs) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValuePairs.length; i += 2) {
            map.put(String.valueOf(keyValuePairs[i]), keyValuePairs[i + 1]);
        }
        return map;
    }

    /** Allows running the test API on its own: {@code java ... LocalApiServer [port]} */
    public static void main(String[] args) throws Exception {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : DEFAULT_PORT;
        LocalApiServer api = new LocalApiServer(port);
        api.start();
        System.out.println("Local Test API listening on " + api.getBaseUrl());
        System.out.println("  POST /api/login");
        System.out.println("  GET  /api/users/{id}");
        System.out.println("  GET  /api/orders/{userId}");
        System.out.println("Press Ctrl+C to stop.");
        Runtime.getRuntime().addShutdownHook(new Thread(api::stop));
        Thread.currentThread().join();
    }
}
