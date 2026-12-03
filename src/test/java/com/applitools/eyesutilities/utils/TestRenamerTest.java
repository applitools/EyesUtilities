package com.applitools.eyesutilities.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.apache.commons.io.IOUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class TestRenamerTest {

    private static final String KEY = "key_123";
    private static final String APP_ID = "app-1";
    private static final ObjectMapper mapper = new ObjectMapper();

    private HttpServer server;
    private final List<String> requests = new ArrayList<>();
    private final List<Map<String, String>> queries = new ArrayList<>();
    private final List<JsonNode> putBodies = new ArrayList<>();
    private String appsResponse;
    private String scenariosResponse;
    private int putStatus = 200;
    /** A scenario id whose PUT fails with 500, for partial-failure tests. */
    private String failPutFor;

    @Before
    public void startServer() throws IOException {
        appsResponse = "{\"apps\":[{\"id\":\"other\",\"name\":\"Checkout Web v2\"},{\"id\":\"" + APP_ID + "\",\"name\":\"Checkout Web\"}]}";
        scenariosResponse = "{\"scenarios\":["
                + "{\"id\":\"sc-1\",\"appId\":\"" + APP_ID + "\",\"name\":\"Login\"},"
                + "{\"id\":\"sc-2\",\"appId\":\"" + APP_ID + "\",\"name\":\"Login extended\"}]}";
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::handle);
        server.start();
    }

    @After
    public void stopServer() {
        server.stop(0);
    }

    private void handle(HttpExchange ex) throws IOException {
        URI uri = ex.getRequestURI();
        requests.add(ex.getRequestMethod() + " " + uri.getPath());
        queries.add(query(uri));
        String body = "{}";
        int status = 200;
        if (ex.getRequestMethod().equals("PUT")) {
            putBodies.add(mapper.readTree(IOUtils.toString(ex.getRequestBody(), StandardCharsets.UTF_8)));
            status = failPutFor != null && uri.getPath().endsWith("/" + failPutFor) ? 500 : putStatus;
        } else if (uri.getPath().equals("/api/baselines/apps/query")) {
            body = appsResponse;
        } else if (uri.getPath().endsWith("/scenarios/query")) {
            body = scenariosResponse;
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, status == 204 ? -1 : bytes.length);
        if (status != 204) {
            try (OutputStream out = ex.getResponseBody()) {
                out.write(bytes);
            }
        }
        ex.close();
    }

    private static Map<String, String> query(URI uri) throws IOException {
        Map<String, String> m = new HashMap<>();
        if (uri.getRawQuery() == null) return m;
        for (String pair : uri.getRawQuery().split("&")) {
            String[] kv = pair.split("=", 2);
            m.put(URLDecoder.decode(kv[0], "UTF-8"), kv.length > 1 ? URLDecoder.decode(kv[1], "UTF-8") : "");
        }
        return m;
    }

    private TestRenamer renamer() {
        return new TestRenamer("http://127.0.0.1:" + server.getAddress().getPort(), KEY);
    }

    private static TestRenamer.Rename rename(String oldName, String newName, String app) {
        return new TestRenamer.Rename(2, oldName, newName, app);
    }

    @Test
    public void shouldRecordOneResultPerRowInOrder() {
        TestRenamer.Summary s = renamer().renameAll(Arrays.asList(
                rename("Login", "Sign in", "Checkout Web"),
                rename("Nope", "x", "Checkout Web")));
        assertEquals(2, s.results.size());
        assertTrue(s.results.get(0).succeeded);
        assertEquals("", s.results.get(0).error);
        assertFalse(s.results.get(1).succeeded);
        assertEquals("test not found", s.results.get(1).error);
    }

    @Test
    public void shouldCountTestsRenamedBeforeAFailureInTheSameRow() {
        scenariosResponse = "{\"scenarios\":["
                + "{\"id\":\"sc-1\",\"appId\":\"" + APP_ID + "\",\"name\":\"Login\"},"
                + "{\"id\":\"sc-2\",\"appId\":\"" + APP_ID + "\",\"name\":\"Login\"}]}";
        failPutFor = "sc-2";
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        assertEquals(1, s.renamed);
        assertFalse(s.results.get(0).succeeded);
        assertTrue(s.results.get(0).error.contains("HTTP 500"));
        assertTrue(s.results.get(0).error.contains("1 matching test was renamed before the failure"));
    }

    @Test
    public void shouldWriteReportWithHeaderAndStatusColumn() throws IOException {
        TestRenamer.Summary s = renamer().renameAll(Arrays.asList(
                rename("Login", "Sign in", "Checkout Web"),
                rename("Cart, empty", "Cart", "Checkout Web")));
        StringWriter out = new StringWriter();
        TestRenamer.writeReport(out, Arrays.asList("oldName", "newName", "appName", "ignored"), s.results);
        assertEquals(Arrays.asList(
                Arrays.asList("oldName", "newName", "appName", "Status"),
                Arrays.asList("Login", "Sign in", "Checkout Web", "Succeeded"),
                Arrays.asList("Cart, empty", "Cart", "Checkout Web", "Failed: test not found")),
                CsvReader.read(new StringReader(out.toString())));
    }

    @Test
    public void shouldWriteReportWithoutHeaderWhenInputHadNone() throws IOException {
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        StringWriter out = new StringWriter();
        TestRenamer.writeReport(out, null, s.results);
        assertEquals(Collections.singletonList(Arrays.asList("Login", "Sign in", "Checkout Web", "Succeeded")),
                CsvReader.read(new StringReader(out.toString())));
    }

    @Test
    public void shouldAcceptTheReportAsInput() throws IOException {
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        StringWriter out = new StringWriter();
        TestRenamer.writeReport(out, Arrays.asList("oldName", "newName", "appName"), s.results);
        List<TestRenamer.Rename> again = TestRenamer.parseRows(CsvReader.read(new StringReader(out.toString())), true);
        assertEquals("Login", again.get(0).oldName);
        assertEquals("Checkout Web", again.get(0).appName);
    }

    @Test
    public void shouldRenameOnlyTheExactlyMatchingTest() {
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        assertEquals(1, s.renamed);
        assertEquals(Collections.emptyList(), s.failures);
        assertEquals(Arrays.asList(
                "GET /api/baselines/apps/query",
                "GET /api/baselines/apps/" + APP_ID + "/scenarios/query",
                "PUT /api/baselines/scenarios/sc-1"), requests);
    }

    @Test
    public void shouldSendTheRenameBody() {
        renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        JsonNode body = putBodies.get(0);
        assertEquals(APP_ID, body.get("appId").asText());
        assertEquals("", body.get("displayName").asText());
        assertEquals("sc-1", body.get("id").asText());
        assertFalse(body.get("isDeleted").asBoolean());
        assertEquals("Sign in", body.get("name").asText());
    }

    @Test
    public void shouldSendLimitAndKeyAsQueryParameters() {
        renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        assertEquals("1000", queries.get(0).get("limit"));
        assertEquals("1000", queries.get(1).get("limit"));
        for (Map<String, String> q : queries) {
            assertEquals(KEY, q.get("apiKey"));
        }
    }

    @Test
    public void shouldLoadTheAppListOnceForAllRows() {
        renamer().renameAll(Arrays.asList(
                rename("Login", "Sign in", "Checkout Web"),
                rename("Login", "Sign in 2", "Checkout Web v2"),
                rename("Login", "Sign in 3", "Nope")));
        assertEquals(1, requests.stream().filter(r -> r.endsWith("/apps/query")).count());
        assertTrue(requests.contains("GET /api/baselines/apps/other/scenarios/query"));
    }

    @Test
    public void shouldRetryLoadingTheAppListAfterAFailure() {
        server.removeContext("/");
        int[] appQueries = {0};
        server.createContext("/", ex -> {
            if (ex.getRequestURI().getPath().endsWith("/apps/query") && appQueries[0]++ == 0) {
                ex.sendResponseHeaders(503, -1);
                ex.close();
                return;
            }
            handle(ex);
        });
        TestRenamer.Summary s = renamer().renameAll(Arrays.asList(
                rename("Login", "Sign in", "Checkout Web"),
                rename("Login", "Sign in", "Checkout Web")));
        assertTrue(s.failures.get(0).contains("HTTP 503"));
        assertTrue(s.results.get(1).succeeded);
    }

    @Test
    public void shouldReportUnknownAppAndContinue() {
        TestRenamer.Summary s = renamer().renameAll(Arrays.asList(
                rename("Login", "Sign in", "Nope"),
                rename("Login", "Sign in", "Checkout Web")));
        assertEquals(1, s.renamed);
        assertEquals(1, s.failures.size());
        assertTrue(s.failures.get(0).contains("app not found"));
    }

    @Test
    public void shouldReportUnknownTest() {
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Logi", "x", "Checkout Web")));
        assertEquals(0, s.renamed);
        assertTrue(s.failures.get(0).contains("test not found"));
    }

    @Test
    public void shouldAcceptNoContentFromRename() {
        putStatus = 204;
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        assertEquals(1, s.renamed);
    }

    @Test
    public void shouldReportHttpErrorWithoutLeakingTheKey() {
        putStatus = 403;
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        assertEquals(0, s.renamed);
        assertTrue(s.failures.get(0).contains("HTTP 403"));
        assertFalse(s.failures.get(0).contains(KEY));
    }

    @Test
    public void shouldSearchEveryPageOfScenarios() {
        scenariosResponse = "{\"scenarios\":[{\"id\":\"sc-9\",\"appId\":\"" + APP_ID + "\",\"name\":\"Other\"}],\"skipTo\":\"page2\"}";
        server.removeContext("/");
        server.createContext("/", ex -> {
            if (ex.getRequestURI().getPath().endsWith("/scenarios/query") && ex.getRequestURI().getRawQuery().contains("skipTo=page2")) {
                scenariosResponse = "{\"scenarios\":[{\"id\":\"sc-1\",\"appId\":\"" + APP_ID + "\",\"name\":\"Login\"}]}";
            }
            handle(ex);
        });
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        assertEquals(1, s.renamed);
        assertEquals("PUT /api/baselines/scenarios/sc-1", requests.get(requests.size() - 1));
    }

    @Test
    public void shouldLoadEveryPageOfApps() {
        appsResponse = "{\"apps\":[{\"id\":\"other\",\"name\":\"Checkout Web v2\"}],\"skipTo\":\"Checkout Web v3\"}";
        server.removeContext("/");
        server.createContext("/", ex -> {
            if (ex.getRequestURI().getRawQuery().contains("skipTo=")) {
                appsResponse = "{\"apps\":[{\"id\":\"" + APP_ID + "\",\"name\":\"Checkout Web\"}]}";
            }
            handle(ex);
        });
        TestRenamer.Summary s = renamer().renameAll(Collections.singletonList(rename("Login", "Sign in", "Checkout Web")));
        assertEquals(1, s.renamed);
        assertEquals("Checkout Web v3", queries.get(1).get("skipTo"));
    }

    @Test
    public void shouldSkipHeaderRowByDefault() {
        List<List<String>> rows = Arrays.asList(
                Arrays.asList("oldName", "newName", "appName"),
                Arrays.asList("Login", "Sign in", "Checkout Web"));
        List<TestRenamer.Rename> renames = TestRenamer.parseRows(rows, true);
        assertEquals(1, renames.size());
        assertEquals("Login", renames.get(0).oldName);
        assertEquals(2, renames.get(0).row);
    }

    @Test
    public void shouldKeepFirstRowWithoutHeader() {
        List<List<String>> rows = Collections.singletonList(Arrays.asList(" Login ", "Sign in", "Checkout Web"));
        TestRenamer.Rename r = TestRenamer.parseRows(rows, false).get(0);
        assertEquals("Login", r.oldName);
        assertEquals("Checkout Web", r.appName);
    }

    @Test
    public void shouldRejectWholeFileWhenARowIsIncomplete() {
        List<List<String>> rows = Arrays.asList(
                Arrays.asList("Login", "Sign in", "Checkout Web"),
                Arrays.asList("Cart", ""));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> TestRenamer.parseRows(rows, false));
        assertTrue(e.getMessage().contains("Row 2"));
    }
}
