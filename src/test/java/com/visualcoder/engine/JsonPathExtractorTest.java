package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsonPathExtractorTest {

    private static final String LOGIN_JSON = """
            {"token":"abc123","userId":101,"message":"Login successful"}""";

    private static final String NESTED_JSON = """
            {"data":{"userId":202,"profile":{"name":"Nested User","active":true,"score":9.5}}}""";

    private static final String ORDERS_JSON = """
            {"userId":101,"orders":[{"orderId":1,"item":"Laptop"},{"orderId":2,"item":"Keyboard"}]}""";

    @Test
    @DisplayName("Simple property extraction, with and without the $ root")
    void simpleProperty() throws Exception {
        assertEquals(101, JsonPathExtractor.extract(LOGIN_JSON, "userId"));
        assertEquals(101, JsonPathExtractor.extract(LOGIN_JSON, "$.userId"));
        assertEquals("abc123", JsonPathExtractor.extract(LOGIN_JSON, "$.token"));
        assertEquals("abc123", JsonPathExtractor.extract(LOGIN_JSON, "token"));
    }

    @Test
    @DisplayName("Nested property extraction at any depth")
    void nestedProperty() throws Exception {
        assertEquals(202, JsonPathExtractor.extract(NESTED_JSON, "$.data.userId"));
        assertEquals("Nested User", JsonPathExtractor.extract(NESTED_JSON, "$.data.profile.name"));
        assertEquals(true, JsonPathExtractor.extract(NESTED_JSON, "$.data.profile.active"));
        assertEquals(9.5, JsonPathExtractor.extract(NESTED_JSON, "$.data.profile.score"));
    }

    @Test
    @DisplayName("Array element extraction by index")
    void arrayElement() throws Exception {
        assertEquals(1, JsonPathExtractor.extract(ORDERS_JSON, "$.orders[0].orderId"));
        assertEquals("Keyboard", JsonPathExtractor.extract(ORDERS_JSON, "$.orders[1].item"));
        assertEquals(2, JsonPathExtractor.extract(ORDERS_JSON, "orders[1].orderId"));
        // dotted index form is accepted as an equivalent spelling
        assertEquals("Laptop", JsonPathExtractor.extract(ORDERS_JSON, "orders.0.item"));
    }

    @Test
    @DisplayName("Root level array and bracket quoted property names")
    void rootArrayAndQuotedProperty() throws Exception {
        assertEquals("b", JsonPathExtractor.extract("[{\"a\":\"b\"}]", "$[0].a"));
        assertEquals(101, JsonPathExtractor.extract(LOGIN_JSON, "$['userId']"));
    }

    @Test
    @DisplayName("Missing property reports a meaningful error instead of returning null")
    void missingProperty() {
        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract(LOGIN_JSON, "$.doesNotExist"));
        assertTrue(ex.getMessage().contains("doesNotExist"), ex.getMessage());
        assertTrue(ex.getMessage().contains("Available fields"), ex.getMessage());
    }

    @Test
    @DisplayName("Array index out of bounds is reported")
    void indexOutOfBounds() {
        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract(ORDERS_JSON, "$.orders[9].orderId"));
        assertTrue(ex.getMessage().contains("out of bounds"), ex.getMessage());
    }

    @Test
    @DisplayName("Invalid JSON and empty bodies are reported")
    void invalidJson() {
        assertTrue(assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract("<html>not json</html>", "$.userId"))
                .getMessage().contains("not valid JSON"));

        assertTrue(assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract("", "$.userId"))
                .getMessage().contains("no response body"));
    }

    @Test
    @DisplayName("A null JSON value is an error, not a silent null variable")
    void explicitNullValue() {
        WorkflowException ex = assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract("{\"userId\":null}", "$.userId"));
        assertTrue(ex.getMessage().contains("null"), ex.getMessage());
    }

    @Test
    @DisplayName("Unsupported JSONPath features are rejected explicitly")
    void unsupportedSyntax() {
        assertTrue(assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract(ORDERS_JSON, "$.orders[*].orderId"))
                .getMessage().contains("Wildcards"));
        assertTrue(assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract(ORDERS_JSON, "$..orderId"))
                .getMessage().contains("Recursive descent"));
        assertTrue(assertThrows(WorkflowException.class,
                () -> JsonPathExtractor.extract(ORDERS_JSON, "$.orders[?(@.orderId==1)]"))
                .getMessage().contains("Filter expressions"));
    }

    @Test
    @DisplayName("Objects and arrays are returned as compact JSON text")
    void containerValues() throws Exception {
        Object orders = JsonPathExtractor.extract(ORDERS_JSON, "$.orders");
        assertTrue(orders instanceof String);
        assertTrue(((String) orders).startsWith("["));
    }

    @org.junit.jupiter.api.Test
    void plainFieldNameWorksLikeDollarPath() throws Exception {
        String json = "{\"userId\": 101, \"user\": {\"id\": 7}}";
        org.junit.jupiter.api.Assertions.assertEquals(
                JsonPathExtractor.extract(json, "$.userId"), JsonPathExtractor.extract(json, "userId"));
        org.junit.jupiter.api.Assertions.assertEquals(
                JsonPathExtractor.extract(json, "$.user.id"), JsonPathExtractor.extract(json, "user.id"));
    }
}
