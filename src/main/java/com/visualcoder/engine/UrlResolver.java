package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;

/** Joins the workflow Base URL with short request paths such as {@code /login}. */
public final class UrlResolver {

    /** Base URL used when none has been set explicitly. */
    public static final String DEFAULT_BASE_URL = "http://localhost:8080/api";

    private UrlResolver() {
    }

    /**
     * Returns {@code url} unchanged unless it starts with "/", in which case the base URL is
     * prepended (a trailing slash on the base is not doubled). Full URLs pass through as-is.
     *
     * @throws WorkflowException if a short path is used but no Base URL is set
     */
    public static String join(String baseUrl, String url) throws WorkflowException {
        if (url == null) {
            return null;
        }
        String trimmed = url.trim();
        if (!trimmed.startsWith("/")) {
            return url;
        }
        String base = baseUrl == null ? "" : baseUrl.trim();
        if (base.isEmpty()) {
            throw new WorkflowException("The web address " + trimmed
                    + " starts with \"/\" but no Base URL is set. Fill in the Base URL box at the top, "
                    + "or use a full address starting with http://");
        }
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + trimmed;
    }
}
