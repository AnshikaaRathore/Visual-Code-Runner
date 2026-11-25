package com.visualcoder.engine;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.visualcoder.exception.WorkflowException;

import java.util.ArrayList;
import java.util.List;

/**
 * Extracts values out of a JSON document using a documented, well defined subset of JSONPath.
 *
 * <h3>Supported syntax</h3>
 * <ul>
 *   <li>{@code userId} and {@code $.userId} - top level property</li>
 *   <li>{@code $.data.userId} - nested property (any depth)</li>
 *   <li>{@code $.orders[0].orderId} - array element by index</li>
 *   <li>{@code $[0].name} - root level array</li>
 *   <li>{@code orders.0.orderId} - dotted index form, equivalent to {@code orders[0].orderId}</li>
 *   <li>{@code $} - the whole document</li>
 * </ul>
 *
 * <h3>Deliberately NOT supported</h3>
 * wildcards ({@code $.orders[*]}), recursive descent ({@code $..id}),
 * filter expressions ({@code $.orders[?(@.id==1)]}), slices and functions.
 * Such a path produces a clear {@link WorkflowException} instead of silently returning null.
 */
public final class JsonPathExtractor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonPathExtractor() {
    }

    /**
     * Parses {@code json} and extracts {@code path}.
     *
     * @return the extracted value as a plain Java value (Integer, Long, Double, Boolean,
     *         String) or, for an object/array node, its compact JSON text
     * @throws WorkflowException if the body is empty, is not valid JSON, the path syntax is
     *                           unsupported, or the path does not exist in the document
     */
    public static Object extract(String json, String path) throws WorkflowException {
        if (json == null || json.isBlank()) {
            throw new WorkflowException("Cannot extract " + path
                    + ": there is no response body available from a preceding Send Request block.");
        }
        if (path == null || path.isBlank()) {
            throw new WorkflowException("JSON extraction path is empty. Set a field name such as userId on the block.");
        }

        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException ex) {
            throw new WorkflowException("Response body is not valid JSON, so " + path
                    + " cannot be extracted: " + ex.getOriginalMessage(), ex);
        }
        if (root == null || root.isMissingNode()) {
            throw new WorkflowException("Response body did not parse into a JSON document.");
        }

        List<String> tokens = tokenize(path);
        JsonNode current = root;
        StringBuilder walked = new StringBuilder("$");

        for (String token : tokens) {
            if (current == null || current.isMissingNode() || current.isNull()) {
                throw new WorkflowException("JSON path " + path + " not found: " + walked
                        + " is null or missing, so " + token + " cannot be read.");
            }

            if (isIndex(token)) {
                int index = Integer.parseInt(token);
                if (!current.isArray()) {
                    throw new WorkflowException("JSON path " + path + " not found: " + walked
                            + " is not an array, so index [" + index + "] cannot be applied.");
                }
                if (index < 0 || index >= current.size()) {
                    throw new WorkflowException("JSON path " + path + " not found: index " + index
                            + " is out of bounds for " + walked + ", which has " + current.size() + " element(s).");
                }
                current = current.get(index);
                walked.append('[').append(index).append(']');
            } else {
                if (!current.isObject()) {
                    throw new WorkflowException("JSON path " + path + " not found: " + walked
                            + " is not a JSON object, so property " + token + " cannot be read.");
                }
                if (!current.has(token)) {
                    throw new WorkflowException("JSON path " + path + " not found: property " + token
                            + " does not exist in " + walked + ". Available fields: " + fieldNames(current));
                }
                current = current.get(token);
                walked.append('.').append(token);
            }
        }

        if (current == null || current.isMissingNode()) {
            throw new WorkflowException("JSON path " + path + " resolved to a missing node.");
        }
        if (current.isNull()) {
            throw new WorkflowException("JSON path " + path + " exists but its value is null.");
        }

        return toJavaValue(current);
    }

    /** Splits a path into property/index tokens, rejecting unsupported JSONPath features. */
    static List<String> tokenize(String rawPath) throws WorkflowException {
        String path = rawPath.trim();

        if (path.contains("..")) {
            throw new WorkflowException("Recursive descent (..) is not supported in extraction paths. Use an explicit path such as $.data.userId.");
        }
        if (path.contains("*")) {
            throw new WorkflowException("Wildcards (*) are not supported in extraction paths. Use an explicit index such as $.orders[0].orderId.");
        }
        if (path.contains("?") || path.contains("@")) {
            throw new WorkflowException("Filter expressions are not supported in extraction paths. Use an explicit index such as $.orders[0].orderId.");
        }

        // Normalise the optional JSONPath root.
        if (path.equals("$")) {
            return List.of();
        }
        if (path.startsWith("$.")) {
            path = path.substring(2);
        } else if (path.startsWith("$")) {
            path = path.substring(1);
        }
        // Tolerate a leading dot or slash, as the mock engine did.
        while (path.startsWith(".") || path.startsWith("/")) {
            path = path.substring(1);
        }
        if (path.isEmpty()) {
            return List.of();
        }

        List<String> tokens = new ArrayList<>();
        StringBuilder buffer = new StringBuilder();

        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '.' || c == '/') {
                flush(buffer, tokens);
            } else if (c == '[') {
                flush(buffer, tokens);
                int close = path.indexOf(']', i);
                if (close < 0) {
                    throw new WorkflowException("Malformed extraction path " + rawPath + ": missing closing bracket.");
                }
                String inside = path.substring(i + 1, close).trim();
                // Support bracket-quoted property names: ['userId'] or ["userId"]
                if (inside.length() >= 2
                        && ((inside.startsWith("'") && inside.endsWith("'"))
                        || (inside.startsWith("\"") && inside.endsWith("\"")))) {
                    tokens.add(inside.substring(1, inside.length() - 1));
                } else if (isIndex(inside)) {
                    tokens.add(inside);
                } else {
                    throw new WorkflowException("Malformed extraction path " + rawPath
                            + ": [" + inside + "] is neither a numeric index nor a quoted property name.");
                }
                i = close;
            } else {
                buffer.append(c);
            }
        }
        flush(buffer, tokens);

        if (tokens.isEmpty()) {
            throw new WorkflowException("Extraction path " + rawPath + " did not contain any property or index.");
        }
        return tokens;
    }

    private static void flush(StringBuilder buffer, List<String> tokens) {
        if (buffer.length() > 0) {
            tokens.add(buffer.toString().trim());
            buffer.setLength(0);
        }
    }

    private static boolean isIndex(String token) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        for (int i = 0; i < token.length(); i++) {
            if (!Character.isDigit(token.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static String fieldNames(JsonNode objectNode) {
        List<String> names = new ArrayList<>();
        objectNode.fieldNames().forEachRemaining(names::add);
        return names.isEmpty() ? "(none)" : String.join(", ", names);
    }

    /** Converts a JSON node to the plain Java value stored in the ExecutionContext. */
    static Object toJavaValue(JsonNode node) {
        if (node.isInt()) {
            return node.intValue();
        }
        if (node.isLong()) {
            return node.longValue();
        }
        if (node.isDouble() || node.isFloat() || node.isBigDecimal()) {
            return node.doubleValue();
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        // Objects and arrays are stored as their compact JSON text so they remain printable.
        return node.toString();
    }

    /** True when the text parses as JSON. Used to decide whether to pretty print a response. */
    public static boolean isJson(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        try {
            MAPPER.readTree(text);
            return true;
        } catch (JsonProcessingException ex) {
            return false;
        }
    }
}
