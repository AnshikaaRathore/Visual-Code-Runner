package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.ExecutionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VariableResolverTest {

    private ExecutionContext context;

    @BeforeEach
    void setUp() {
        context = new ExecutionContext();
        context.setVariable("userId", 101);
        context.setVariable("token", "abc123");
    }

    @Test
    @DisplayName("URL substitution with both {name} and {{name}} forms")
    void urlSubstitution() throws Exception {
        assertEquals("http://localhost:8080/api/orders/101",
                VariableResolver.resolveStrict("http://localhost:8080/api/orders/{userId}", context, "URL"));
        assertEquals("http://localhost:8080/api/orders/101",
                VariableResolver.resolveStrict("http://localhost:8080/api/orders/{{userId}}", context, "URL"));
    }

    @Test
    @DisplayName("Header substitution")
    void headerSubstitution() throws Exception {
        assertEquals("Authorization: Bearer abc123\nAccept: application/json",
                VariableResolver.resolveStrict("Authorization: Bearer {token}\nAccept: application/json",
                        context, "request headers"));
    }

    @Test
    @DisplayName("Body substitution leaves literal JSON braces untouched")
    void bodySubstitution() throws Exception {
        String body = "{\n  \"user\": {userId},\n  \"token\": \"{{token}}\"\n}";
        String resolved = VariableResolver.resolveStrict(body, context, "request body");
        assertTrue(resolved.contains("\"user\": 101"), resolved);
        assertTrue(resolved.contains("\"token\": \"abc123\""), resolved);
        assertTrue(resolved.startsWith("{"), resolved);
        assertTrue(resolved.endsWith("}"), resolved);
    }

    @Test
    @DisplayName("A JSON body with no placeholders is returned unchanged")
    void jsonBodyWithoutPlaceholders() throws Exception {
        String body = "{\"username\": \"testuser\", \"password\": \"password123\"}";
        assertEquals(body, VariableResolver.resolveStrict(body, context, "request body"));
    }

    @Test
    @DisplayName("An undefined variable is a hard error, never a silently wrong request")
    void undefinedVariable() {
        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> VariableResolver.resolveStrict("http://localhost/api/{orderId}", context, "URL"));
        assertTrue(ex.getMessage().contains("orderId"), ex.getMessage());
        assertTrue(ex.getMessage().contains("Currently defined"), ex.getMessage());
    }

    @Test
    @DisplayName("All missing variables are named at once")
    void multipleUndefinedVariables() {
        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> VariableResolver.resolveStrict("{a}/{b}", new ExecutionContext(), "URL"));
        assertTrue(ex.getMessage().contains("a"), ex.getMessage());
        assertTrue(ex.getMessage().contains("b"), ex.getMessage());
    }

    @Test
    @DisplayName("Lenient resolution keeps unknown placeholders in place")
    void lenientResolution() {
        assertEquals("101/{orderId}",
                VariableResolver.resolveLenient("{userId}/{orderId}", context));
    }

    @Test
    @DisplayName("Placeholder discovery")
    void placeholderDiscovery() {
        assertEquals(java.util.Set.of("userId", "token"),
                VariableResolver.findPlaceholders("{userId} and {{token}}"));
        assertTrue(VariableResolver.findPlaceholders("{\"a\": \"b\"}").isEmpty());
    }

    @Test
    @DisplayName("JSON body with {userId} keeps its closing brace (resolver and context)")
    void jsonBodyKeepsClosingBrace() throws WorkflowException {
        context.setVariable("userId", 101);
        String body = "{\"id\":{userId}}";
        assertEquals("{\"id\":101}", VariableResolver.resolveStrict(body, context, "body"));
        assertEquals("{\"id\":101}", context.resolvePlaceholders(body));
        assertEquals("{\"id\":101}", context.resolvePlaceholders("{\"id\":{{userId}}}"));
        assertEquals(java.util.Set.of("userId"), VariableResolver.findPlaceholders(body));
    }
}
