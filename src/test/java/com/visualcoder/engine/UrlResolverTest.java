package com.visualcoder.engine;

import com.visualcoder.exception.WorkflowException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class UrlResolverTest {

    @Test
    void shortPathGetsBaseUrlPrepended() throws Exception {
        assertEquals("http://localhost:8080/api/login",
                UrlResolver.join("http://localhost:8080/api", "/login"));
    }

    @Test
    void trailingSlashOnBaseIsNotDoubled() throws Exception {
        assertEquals("http://localhost:8080/api/orders/5",
                UrlResolver.join("http://localhost:8080/api/", "/orders/5"));
    }

    @Test
    void fullUrlIsLeftAlone() throws Exception {
        assertEquals("https://example.com/x",
                UrlResolver.join("http://localhost:8080/api", "https://example.com/x"));
    }

    @Test
    void shortPathWithoutBaseUrlGivesFriendlyError() {
        WorkflowException ex = assertThrows(WorkflowException.class, () -> UrlResolver.join("  ", "/login"));
        assertEquals(true, ex.getMessage().contains("Base URL"));
    }
}
