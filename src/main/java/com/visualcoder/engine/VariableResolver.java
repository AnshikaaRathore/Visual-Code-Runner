package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import com.visualcoder.model.ExecutionContext;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Substitutes workflow variables into request URLs, headers and bodies.
 *
 * <h3>Placeholder convention</h3>
 * Both <code>{name}</code> and <code>{{name}}</code> are accepted and mean the same thing.
 * A variable name may contain letters, digits, underscore, dot and hyphen. Anything else
 * (notably JSON object braces, which always contain quotes or colons) is left untouched,
 * so a JSON request body can be written literally and still contain placeholders.
 *
 * <h3>Undefined variables</h3>
 * {@link #resolveStrict} throws a {@link WorkflowException} naming every missing variable,
 * so the engine never sends a request containing an unresolved placeholder.
 */
public final class VariableResolver {

    /** Matches {name} and {{name}}. */
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([a-zA-Z0-9_.-]+)\\}\\}|\\{([a-zA-Z0-9_.-]+)\\}");

    private VariableResolver() {
    }

    /**
     * Replaces every placeholder with its variable value.
     *
     * @param fieldName where the text came from, used in the error message (for example "URL")
     * @throws WorkflowException if any placeholder has no matching variable in the context
     */
    public static String resolveStrict(String input, ExecutionContext context, String fieldName)
            throws WorkflowException {
        if (input == null || input.isEmpty()) {
            return input;
        }
        Map<String, Object> variables = context != null ? context.getVariables() : Map.of();

        List<String> missing = new ArrayList<>(findMissing(input, variables));
        if (!missing.isEmpty()) {
            throw new WorkflowException("Undefined variable(s) " + String.join(", ", missing)
                    + " used in the " + fieldName + ". Add an Extract JSON Value block that stores "
                    + (missing.size() == 1 ? "this variable" : "these variables") + " before this request."
                    + (variables.isEmpty() ? " No variables are currently defined."
                    : " Currently defined: " + String.join(", ", variables.keySet()) + "."));
        }

        return substitute(input, variables);
    }

    /**
     * Replaces the placeholders it can and leaves unknown ones in place.
     * Used for display or preview purposes, never for sending a real request.
     */
    public static String resolveLenient(String input, ExecutionContext context) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        return substitute(input, context != null ? context.getVariables() : Map.of());
    }

    /** Returns the placeholder names used in {@code input} that have no value in the context. */
    public static Set<String> findMissing(String input, Map<String, Object> variables) {
        Set<String> missing = new LinkedHashSet<>();
        if (input == null || input.isEmpty()) {
            return missing;
        }
        Matcher matcher = PLACEHOLDER.matcher(input);
        while (matcher.find()) {
            String name = nameOf(matcher);
            if (variables == null || !variables.containsKey(name)) {
                missing.add(name);
            }
        }
        return missing;
    }

    /** Returns every placeholder name referenced by {@code input}. */
    public static Set<String> findPlaceholders(String input) {
        Set<String> names = new LinkedHashSet<>();
        if (input == null || input.isEmpty()) {
            return names;
        }
        Matcher matcher = PLACEHOLDER.matcher(input);
        while (matcher.find()) {
            names.add(nameOf(matcher));
        }
        return names;
    }

    /** Name captured by whichever alternative ({{name}} or {name}) matched. */
    private static String nameOf(Matcher matcher) {
        return matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
    }

    private static String substitute(String input, Map<String, Object> variables) {
        if (variables == null || variables.isEmpty()) {
            return input;
        }
        Matcher matcher = PLACEHOLDER.matcher(input);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = nameOf(matcher);
            String replacement = variables.containsKey(name)
                    ? String.valueOf(variables.get(name))
                    : matcher.group(0);
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
