package com.applitools.eyesutilities.utils;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Bulk-renames tests (baseline scenarios). For each rename: look up the app id by app name, find
 * the scenarios of that app whose name is exactly the old name, and PUT each one with the new name.
 * A failing row is reported and skipped; the remaining rows still run.
 */
public class TestRenamer {
    private static final int APPS_PAGE_SIZE = 1000;
    private static final int APPS_MAX_PAGES = 100;
    private static final int SCENARIOS_LIMIT = 1000;
    private static final int SCENARIOS_MAX_PAGES = 100;
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final ObjectMapper mapper = new ObjectMapper();

    /** One CSV row: old test name, new test name, app name. */
    public static final class Rename {
        public final int row;
        public final String oldName;
        public final String newName;
        public final String appName;

        public Rename(int row, String oldName, String newName, String appName) {
            this.row = row;
            this.oldName = oldName;
            this.newName = newName;
            this.appName = appName;
        }
    }

    /** Outcome of one CSV row. */
    public static final class Result {
        public final Rename rename;
        public final boolean succeeded;
        /** Empty on success; the reason on failure. */
        public final String error;

        Result(Rename rename, boolean succeeded, String error) {
            this.rename = rename;
            this.succeeded = succeeded;
            this.error = error;
        }
    }

    public static final class Summary {
        /** Tests renamed, counting each matching test of a row (a row can match more than one). */
        public int renamed;
        public final List<String> failures = new ArrayList<>();
        /** One per row, in CSV order. */
        public final List<Result> results = new ArrayList<>();
    }

    public static final String REPORT_STATUS_HEADER = "Status";
    static final String SUCCEEDED = "Succeeded";
    static final String FAILED = "Failed";

    private final OkHttpClient client;
    private final HttpUrl baseUrl;
    private final String apiKey;
    /** App name → app id for every app of the account; null until loaded. */
    private Map<String, String> appIds;

    public TestRenamer(String baseUrl, String apiKey) {
        this(new OkHttpClient(), baseUrl, apiKey);
    }

    TestRenamer(OkHttpClient client, String baseUrl, String apiKey) {
        HttpUrl parsed = HttpUrl.parse(baseUrl);
        if (parsed == null) throw new IllegalArgumentException("Invalid Applitools server: " + baseUrl);
        this.client = client;
        this.baseUrl = parsed;
        this.apiKey = apiKey;
    }

    /**
     * Turns CSV rows into renames. Columns: old name, new name, app name. The whole
     * file is validated before anything is renamed, so a typo can't leave a half-applied rename.
     */
    public static List<Rename> parseRows(List<List<String>> rows, boolean hasHeader) {
        List<Rename> renames = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (int i = hasHeader ? 1 : 0; i < rows.size(); i++) {
            List<String> cols = rows.get(i);
            int rowNumber = i + 1;
            String oldName = column(cols, 0);
            String newName = column(cols, 1);
            String appName = column(cols, 2);
            if (oldName.isEmpty() || newName.isEmpty() || appName.isEmpty()) {
                errors.add(String.format("Row %d: needs old name, new name and app name (got %s).", rowNumber, cols));
                continue;
            }
            renames.add(new Rename(rowNumber, oldName, newName, appName));
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException("Invalid CSV, nothing was renamed:\n" + String.join("\n", errors));
        }
        return renames;
    }

    private static String column(List<String> cols, int index) {
        return index < cols.size() ? cols.get(index).trim() : "";
    }

    public Summary renameAll(List<Rename> renames) {
        Summary summary = new Summary();
        for (Rename r : renames) {
            String label = String.format("Row %d: '%s' -> '%s' (app '%s')", r.row, r.oldName, r.newName, r.appName);
            int[] done = {0};
            try {
                rename(r, done);
                summary.renamed += done[0];
                summary.results.add(new Result(r, true, ""));
                System.out.printf("%s: renamed %d test%s.%n", label, done[0], done[0] == 1 ? "" : "s");
            } catch (Exception e) {
                summary.renamed += done[0];
                String error = e.getMessage();
                if (done[0] > 0) error += String.format(" (%d matching test%s renamed before the failure)", done[0], done[0] == 1 ? " was" : "s were");
                summary.failures.add(label + ": " + error);
                summary.results.add(new Result(r, false, error));
                System.out.printf("%s: FAILED - %s%n", label, error);
            }
        }
        return summary;
    }

    /** Renames every exact match of the row; done[0] counts the PUTs that succeeded, even if a later one fails. */
    private void rename(Rename r, int[] done) throws IOException {
        if (r.oldName.equals(r.newName)) throw new IllegalStateException("old and new names are the same");
        String appId = findAppId(r.appName);
        if (appId == null) throw new IllegalStateException("app not found");

        List<JsonNode> scenarios = findScenarios(appId, r.oldName);
        if (scenarios.isEmpty()) throw new IllegalStateException("test not found");

        for (JsonNode scenario : scenarios) {
            String scenarioAppId = scenario.path("appId").asText(appId);
            renameScenario(scenario.path("id").asText(), scenarioAppId, r.newName);
            done[0]++;
        }
    }

    /**
     * Writes the report: the input's three columns plus a status column holding "Succeeded" or
     * "Failed: reason". The report can be fed back in as input; the extra column is ignored, so the
     * failed rows, filtered, make a retry file. Pass a null header to write no header row.
     */
    public static void writeReport(Writer out, List<String> header, List<Result> results) throws IOException {
        if (header != null) {
            List<String> cells = new ArrayList<>();
            for (int i = 0; i < 3; i++) cells.add(column(header, i));
            cells.add(REPORT_STATUS_HEADER);
            CsvWriter.writeRow(out, cells);
        }
        for (Result result : results) {
            Rename r = result.rename;
            String status = result.succeeded ? SUCCEEDED : FAILED + ": " + result.error;
            CsvWriter.writeRow(out, Arrays.asList(r.oldName, r.newName, r.appName, status));
        }
        out.flush();
    }

    private String findAppId(String appName) throws IOException {
        if (appIds == null) appIds = loadAppIds();
        return appIds.get(appName);
    }

    /**
     * Fetches every app of the account, in large pages, into an app name → app id map that all rows
     * look up. Only cached once fully loaded, so a failed load is retried by the next row.
     */
    private Map<String, String> loadAppIds() throws IOException {
        Map<String, String> ids = new HashMap<>();
        String skipTo = null;
        for (int page = 0; page < APPS_MAX_PAGES; page++) {
            HttpUrl.Builder url = api("apps/query").addQueryParameter("limit", String.valueOf(APPS_PAGE_SIZE));
            if (skipTo != null) url.addQueryParameter("skipTo", skipTo);
            JsonNode body = getJson(withAuth(url));
            for (JsonNode app : body.path("apps")) {
                String name = app.path("name").asText("");
                String id = app.path("id").asText("");
                // The first app wins if two share a name.
                if (!name.isEmpty() && !id.isEmpty()) ids.putIfAbsent(name, id);
            }
            String next = body.path("skipTo").asText("");
            if (next.isEmpty() || next.equals(skipTo) || body.path("apps").size() == 0) break;
            skipTo = next;
        }
        System.out.printf("Loaded %d app%s.%n", ids.size(), ids.size() == 1 ? "" : "s");
        return ids;
    }

    private List<JsonNode> findScenarios(String appId, String testName) throws IOException {
        // The app's whole scenario list is fetched (page by page) and filtered here by exact name.
        List<JsonNode> matches = new ArrayList<>();
        String skipTo = null;
        for (int page = 0; page < SCENARIOS_MAX_PAGES; page++) {
            HttpUrl.Builder url = api("apps").addPathSegment(appId).addPathSegments("scenarios/query")
                    .addQueryParameter("limit", String.valueOf(SCENARIOS_LIMIT));
            if (skipTo != null) url.addQueryParameter("skipTo", skipTo);
            JsonNode body = getJson(withAuth(url));
            for (JsonNode scenario : body.path("scenarios")) {
                if (testName.equals(scenario.path("name").asText())) matches.add(scenario);
            }
            String next = body.path("skipTo").asText("");
            if (next.isEmpty() || next.equals(skipTo) || body.path("scenarios").size() == 0) break;
            skipTo = next;
        }
        return matches;
    }

    private void renameScenario(String scenarioId, String appId, String newName) throws IOException {
        ObjectNode payload = mapper.createObjectNode();
        payload.put("appId", appId);
        payload.put("displayName", "");
        payload.put("id", scenarioId);
        payload.put("isDeleted", false);
        payload.put("name", newName);

        HttpUrl url = withAuth(api("scenarios").addPathSegment(scenarioId));
        Request request = new Request.Builder()
                .url(url)
                .put(RequestBody.create(mapper.writeValueAsString(payload), JSON))
                .build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) throw httpError("PUT", url, response);
        }
    }

    private HttpUrl.Builder api(String pathSegments) {
        return baseUrl.newBuilder().addPathSegments("api/baselines").addPathSegments(pathSegments);
    }

    private HttpUrl withAuth(HttpUrl.Builder url) {
        return url.addQueryParameter("apiKey", apiKey).build();
    }

    private JsonNode getJson(HttpUrl url) throws IOException {
        Request request = new Request.Builder().url(url).get().build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful()) throw httpError("GET", url, response);
            ResponseBody body = response.body();
            return mapper.readTree(body == null ? "{}" : body.string());
        }
    }

    /** The message names only the path, so the API key in the query string never reaches the log. */
    private static IOException httpError(String method, HttpUrl url, Response response) {
        return new IOException(String.format("%s %s returned HTTP %d", method, url.encodedPath(), response.code()));
    }
}
