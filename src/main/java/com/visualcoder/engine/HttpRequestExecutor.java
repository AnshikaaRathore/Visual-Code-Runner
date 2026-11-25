package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Performs REAL HTTP requests using the JDK {@link HttpClient}.
 *
 * This class is intentionally free of workflow knowledge: it receives a fully
 * resolved method / url / headers / body (all variables already substituted) and
 * returns an {@link HttpResponseData}. All failures are translated into
 * {@link WorkflowException} with messages that are safe to show in the UI.
 */
public class HttpRequestExecutor {

    /** HTTP methods supported by the REQUEST block. */
    public static final Set<String> SUPPORTED_METHODS = Set.of("GET", "POST", "PUT", "DELETE");

    /** Headers the JDK HttpClient manages itself and refuses to let callers set. */
    private static final Set<String> RESTRICTED_HEADERS = Set.of(
            "connection", "content-length", "expect", "host", "upgrade");

    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(10);
    public static final Duration DEFAULT_REQUEST_TIMEOUT = Duration.ofSeconds(15);

    private final HttpClient client;
    private final Duration defaultRequestTimeout;

    public HttpRequestExecutor() {
        this(DEFAULT_CONNECT_TIMEOUT, DEFAULT_REQUEST_TIMEOUT);
    }

    public HttpRequestExecutor(Duration connectTimeout, Duration requestTimeout) {
        this.defaultRequestTimeout = requestTimeout != null ? requestTimeout : DEFAULT_REQUEST_TIMEOUT;
        this.client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(connectTimeout != null ? connectTimeout : DEFAULT_CONNECT_TIMEOUT)
                .build();
    }

    /**
     * Executes a real HTTP request.
     *
     * @param method     GET / POST / PUT / DELETE (case insensitive)
     * @param url        absolute http(s) URL, variables already substituted
     * @param rawHeaders newline separated "Key: Value" pairs (may be null or blank)
     * @param body       request body (may be null or blank)
     * @param timeout    per-request timeout; null falls back to the executor default
     * @throws WorkflowException for unsupported methods, malformed URLs, timeouts,
     *                           connection failures and any other transport error
     */
    public HttpResponseData execute(String method, String url, String rawHeaders, String body, Duration timeout)
            throws WorkflowException {

        String normalizedMethod = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        if (normalizedMethod.isEmpty()) {
            throw new WorkflowException("HTTP method is missing. Expected one of " + SUPPORTED_METHODS);
        }
        if (!SUPPORTED_METHODS.contains(normalizedMethod)) {
            throw new WorkflowException("Unsupported HTTP method " + method
                    + ". Supported methods are " + SUPPORTED_METHODS);
        }

        String trimmedUrl = url == null ? "" : url.trim();
        if (trimmedUrl.isEmpty()) {
            throw new WorkflowException("The web address is empty. Set one on the Send Request block.");
        }

        URI uri = parseUri(trimmedUrl);
        Map<String, String> headers = parseHeaders(rawHeaders);
        String requestBody = body != null ? body : "";

        HttpRequest.BodyPublisher publisher = requestBody.isEmpty()
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(requestBody);

        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(timeout != null ? timeout : defaultRequestTimeout)
                .method(normalizedMethod, publisher);

        Map<String, String> appliedHeaders = new LinkedHashMap<>();
        for (Map.Entry<String, String> header : headers.entrySet()) {
            if (RESTRICTED_HEADERS.contains(header.getKey().toLowerCase(Locale.ROOT))) {
                // Skipped on purpose: the JDK client manages these and throws if we set them.
                continue;
            }
            try {
                builder.header(header.getKey(), header.getValue());
                appliedHeaders.put(header.getKey(), header.getValue());
            } catch (IllegalArgumentException ex) {
                throw new WorkflowException("Invalid HTTP header " + header.getKey() + ": " + ex.getMessage(), ex);
            }
        }

        HttpRequest request;
        try {
            request = builder.build();
        } catch (IllegalArgumentException | IllegalStateException ex) {
            throw new WorkflowException("Could not build HTTP request: " + ex.getMessage(), ex);
        }

        long start = System.currentTimeMillis();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            long elapsed = System.currentTimeMillis() - start;

            Map<String, List<String>> responseHeaders = new LinkedHashMap<>(response.headers().map());

            return new HttpResponseData(
                    normalizedMethod,
                    uri.toString(),
                    appliedHeaders,
                    requestBody,
                    response.statusCode(),
                    responseHeaders,
                    response.body(),
                    elapsed);

        } catch (HttpTimeoutException ex) {
            throw new WorkflowException("Request timed out after "
                    + (timeout != null ? timeout : defaultRequestTimeout).toMillis()
                    + " ms: " + normalizedMethod + " " + uri, ex);
        } catch (ConnectException ex) {
            throw new WorkflowException("Connection refused for " + uri
                    + ". Is the target server running? Start the Local Test API if you are calling localhost.", ex);
        } catch (UnknownHostException ex) {
            throw new WorkflowException("Unknown host " + uri.getHost() + " for " + uri, ex);
        } catch (IOException ex) {
            throw new WorkflowException("I/O error while calling " + uri + ": "
                    + (ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName()), ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new WorkflowException("HTTP request was interrupted (execution cancelled): " + uri, ex);
        }
    }

    private URI parseUri(String url) throws WorkflowException {
        URI uri;
        try {
            uri = new URI(url);
        } catch (URISyntaxException ex) {
            throw new WorkflowException("Malformed URL " + url + ": " + ex.getReason(), ex);
        }
        if (!uri.isAbsolute() || uri.getScheme() == null) {
            throw new WorkflowException("URL " + url
                    + " is not a full web address. Start it with http:// or https://, or begin it with \"/\" to use the Base URL.");
        }
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) {
            throw new WorkflowException("Unsupported URL scheme " + scheme + ". Only http and https are supported.");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new WorkflowException("URL " + url + " has no host component.");
        }
        return uri;
    }

    /**
     * Parses the inspector header editor text.
     * Accepts one "Key: Value" per line; blank lines and lines starting with # are ignored.
     */
    public static Map<String, String> parseHeaders(String rawHeaders) {
        Map<String, String> headers = new LinkedHashMap<>();
        if (rawHeaders == null || rawHeaders.isBlank()) {
            return headers;
        }
        for (String line : rawHeaders.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                continue; // not a valid header line; ignore rather than fail the whole request
            }
            String name = trimmed.substring(0, colon).trim();
            String value = trimmed.substring(colon + 1).trim();
            if (!name.isEmpty()) {
                headers.put(name, value);
            }
        }
        return headers;
    }
}
