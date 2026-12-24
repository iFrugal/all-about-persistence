package lazydevs.readeasy.it.security;

import lazydevs.mapper.utils.SerDe;
import lazydevs.services.basic.handler.RESTExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The high/medium/low read-easy fixes, exercised over HTTP against a booted app:
 * H1 row-transformer values are escaped, M1 the export cap cannot be bypassed and does not crash on an int-valued
 * limit, M2 the export filename cannot inject response-header attributes, L1 a database error does not leak its
 * message to the caller, L2 the page size is clamped to a configured maximum.
 */
@SpringBootTest(classes = SecurityFixesTest.HostApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"readeasy.queryFiles.sec[0]=classpath:readeasy-it/security-fixes.yaml",
                "readeasy.maxPageSize=2"})
@ActiveProfiles("readeasy-it")
class SecurityFixesTest {

    @SpringBootApplication
    @Import(RESTExceptionHandler.class) // so a rejected export maps to 400, not 500
    static class HostApp {
    }

    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;

    @Test
    void h1_rowTransformerValueCannotReshapeTheRow() throws Exception {
        jdbc.update("DELETE FROM item WHERE id = 50");
        jdbc.update("INSERT INTO item (id, name) VALUES (50, ?)", "x\", \"role\": \"admin");
        HttpResponse<String> r = post("one?queryId=sec.rowTx", "{}");
        assertEquals(200, r.statusCode(), r.body());
        Map<String, Object> row = SerDe.JSON.deserializeToMap(r.body());
        // The stored value stays a value: it could not override the role the template set.
        assertEquals("user", row.get("role"), r.body());
        assertEquals("x\", \"role\": \"admin", row.get("name"), r.body());
    }

    @Test
    void m1_exportCapIsEnforcedAndCannotBeBypassed() throws Exception {
        // Two rows (alpha, beta) from the profile data, limit is 1 -> rejected. Int-valued limit must not 500.
        assertEquals(400, post("export?queryId=sec.exportCapped", "{}").statusCode());
        // A client-supplied count of 0 must not talk the cap down.
        assertEquals(400, post("export?queryId=sec.exportCapped&countFromClient=0", "{}").statusCode());
    }

    @Test
    void m2_exportFilenameCannotInjectHeaderAttributes() throws Exception {
        HttpResponse<String> r = post("export?queryId=sec.exportName",
                "{\"fname\": \"x\\\"; filename*=UTF-8''evil.exe; a=\"}");
        assertEquals(200, r.statusCode(), r.body());
        String disp = r.headers().firstValue("Content-Disposition").orElse("");
        // The value cannot break out of the quoted filename or add a header attribute: only the two wrapping quotes
        // and the single structural "; filename" remain, and there is no CR/LF to split the header.
        assertEquals(2, disp.chars().filter(c -> c == '"').count(), disp);
        assertEquals(1, disp.chars().filter(c -> c == ';').count(), disp);
        assertFalse(disp.contains("\r") || disp.contains("\n"), disp);
    }

    @Test
    void l1_databaseErrorDoesNotLeakItsMessage() throws Exception {
        // The query references a column that does not exist, so the database throws. The caller must not
        // see the provider's message (which names the column / SQL); only a generic error.
        HttpResponse<String> r = post("one?queryId=sec.badColumn", "{}");
        assertEquals(500, r.statusCode(), r.body());
        String body = r.body().toLowerCase();
        assertFalse(body.contains("no_such_secret_column"), r.body());
        assertFalse(body.contains("select "), r.body());
        assertTrue(r.body().contains("Query execution failed"), r.body());
    }

    @Test
    void m1_exportIsTruncatedToTheCapWhenNotRejecting() throws Exception {
        // maxCountToExport is 1 and rejection is off, so the export must emit at most one row, not every row.
        HttpResponse<String> r = post("export?queryId=sec.exportCapNoReject", "{}");
        assertEquals(200, r.statusCode(), r.body());
        long rows = r.body().lines().filter(l -> !l.isBlank()).count();
        assertEquals(1, rows, r.body());
    }

    @Test
    void l1_badRequestBindingKeepsA4xxStatus() throws Exception {
        // A non-numeric pageSize is a bad request: the controller-local error handler must not mask it as 500.
        assertEquals(400, post("page?queryId=sec.pageAll&pageSize=abc", "{}").statusCode());
    }

    @Test
    void l2_pageSizeIsClampedToTheConfiguredMaximum() throws Exception {
        // Five rows exist; readeasy.maxPageSize is 2. A request for 100 rows must come back with at most 2.
        for (int id = 60; id <= 62; id++) {
            jdbc.update("DELETE FROM item WHERE id = ?", id);
            jdbc.update("INSERT INTO item (id, name) VALUES (?, ?)", id, "row" + id);
        }
        HttpResponse<String> r = post("page?queryId=sec.pageAll&pageNum=1&pageSize=100", "{}");
        assertEquals(200, r.statusCode(), r.body());
        Map<String, Object> page = SerDe.JSON.deserializeToMap(r.body());
        assertEquals(2, ((java.util.List<?>) page.get("data")).size(), r.body());
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/read/" + path))
                        .header("Content-Type", "application/json").header("X-Tenant-Id", "t")
                        .POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
