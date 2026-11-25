package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.server.LocalApiServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpRequestExecutorTest {

    private static LocalApiServer server;
    private static String base;
    private static final HttpRequestExecutor EXECUTOR = new HttpRequestExecutor();

    @BeforeAll
    static void startServer() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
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

    @Test
    @DisplayName("A real GET request returns status, body and timing")
    void getRequest() throws Exception {
        HttpResponseData response = EXECUTOR.execute("GET", base + "/api/users/101",
                "Accept: application/json", "", null);

        assertEquals(200, response.getStatusCode());
        assertEquals("GET", response.getMethod());
        assertTrue(response.getResponseBody().contains("Test User"), response.getResponseBody());
        assertTrue(response.getContentType().contains("application/json"), response.getContentType());
        assertTrue(response.getDurationMs() >= 0);
        assertTrue(response.toRequestInfo().contains("HTTP 200"));
    }

    @Test
    @DisplayName("A real POST request sends its body")
    void postRequest() throws Exception {
        HttpResponseData response = EXECUTOR.execute("POST", base + "/api/login",
                "Content-Type: application/json",
                "{\"username\":\"testuser\",\"password\":\"password123\"}", null);

        assertEquals(200, response.getStatusCode());
        assertTrue(response.getResponseBody().contains("mock-token-123"), response.getResponseBody());
        assertEquals("{\"username\":\"testuser\",\"password\":\"password123\"}", response.getRequestBody());
    }

    @Test
    @DisplayName("Non-2xx responses are returned, not thrown: assertions decide pass/fail")
    void errorStatusIsReturned() throws Exception {
        assertEquals(404, EXECUTOR.execute("GET", base + "/api/users/999", "", "", null).getStatusCode());
        assertEquals(401, EXECUTOR.execute("POST", base + "/api/login", "Content-Type: application/json",
                "{\"username\":\"testuser\",\"password\":\"nope\"}", null).getStatusCode());
    }

    @Test
    @DisplayName("Malformed and relative URLs are rejected with a clear message")
    void invalidUrl() {
        assertTrue(assertThrows(WorkflowException.class,
                () -> EXECUTOR.execute("GET", "ht!tp://bad url", "", "", null))
                .getMessage().toLowerCase().contains("url"));

        assertTrue(assertThrows(WorkflowException.class,
                () -> EXECUTOR.execute("GET", "/api/users/101", "", "", null))
                .getMessage().contains("not a full web address"));

        assertTrue(assertThrows(WorkflowException.class,
                () -> EXECUTOR.execute("GET", "ftp://example.com/file", "", "", null))
                .getMessage().contains("Unsupported URL scheme"));

        assertTrue(assertThrows(WorkflowException.class,
                () -> EXECUTOR.execute("GET", "", "", "", null))
                .getMessage().contains("web address is empty"));
    }

    @Test
    @DisplayName("An unsupported HTTP method is rejected before anything is sent")
    void unsupportedMethod() {
        assertTrue(assertThrows(WorkflowException.class,
                () -> EXECUTOR.execute("PATCH", base + "/api/users/101", "", "", null))
                .getMessage().contains("Unsupported HTTP method"));
    }

    @Test
    @DisplayName("A refused connection produces an actionable error")
    void connectionFailure() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        } // socket closed: nothing is listening on this port

        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> EXECUTOR.execute("GET", "http://localhost:" + closedPort + "/api/users/101",
                        "", "", Duration.ofSeconds(5)));
        String message = ex.getMessage();
        assertTrue(message.contains("Connection refused") || message.contains("I/O error"), message);
    }

    @Test
    @DisplayName("Header parsing handles blank lines, comments and malformed lines")
    void headerParsing() {
        Map<String, String> headers = HttpRequestExecutor.parseHeaders(
                "Accept: application/json\n\n# a comment\nX-Token: abc: def\nnot-a-header\n");

        assertEquals(2, headers.size());
        assertEquals("application/json", headers.get("Accept"));
        assertEquals("abc: def", headers.get("X-Token"));
    }
}
