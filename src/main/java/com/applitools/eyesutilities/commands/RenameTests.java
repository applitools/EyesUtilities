package com.applitools.eyesutilities.commands;

import com.applitools.eyesutilities.utils.CsvReader;
import com.applitools.eyesutilities.utils.TestRenamer;
import com.beust.jcommander.Parameter;
import com.beust.jcommander.Parameters;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

@Parameters(commandDescription = "Bulk-renames tests from a CSV file of: old name, new name, app name")
public class RenameTests extends BaselineCommand {
    @Parameter(names = {"-f", "-file"}, description = "CSV file with columns: old test name, new test name, app name.", required = true)
    private String csvFile;

    @Parameter(names = {"-nh", "-noHeader"}, description = "The CSV file has no header row; treat the first row as a rename.")
    private boolean noHeader = false;

    static final String DEFAULT_REPORT_FILE = "rename-report.csv";

    @Parameter(names = {"-r", "-report"}, description = "Write a CSV report to " + DEFAULT_REPORT_FILE + ": the input rows plus a Status column (Succeeded, or Failed: reason).")
    private boolean report = false;

    @Parameter(names = {"-rf", "-reportFile"}, description = "Write the report to this file instead of " + DEFAULT_REPORT_FILE + " (implies -r).")
    private String reportFile;

    @Override
    public void run() throws Exception {
        Path path = Paths.get(csvFile);
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("CSV file not found: " + path.toAbsolutePath());
        }
        // Checked up front: a bad report path must not surface only after every rename has run.
        Path reportPath = reportPath(path);

        List<List<String>> rows;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            rows = CsvReader.read(reader);
        }
        List<TestRenamer.Rename> renames = TestRenamer.parseRows(rows, !noHeader);
        if (renames.isEmpty()) {
            System.out.println("No renames found in " + path.toAbsolutePath());
            return;
        }

        System.out.printf("Renaming %d test%s from %s%n", renames.size(), renames.size() == 1 ? "" : "s", path.toAbsolutePath());
        TestRenamer renamer = new TestRenamer("https://" + getFormattedServerUrl(), apiKey);
        TestRenamer.Summary summary = renamer.renameAll(renames);

        System.out.printf("%nRenamed %d test%s; %d row%s failed.%n",
                summary.renamed, summary.renamed == 1 ? "" : "s",
                summary.failures.size(), summary.failures.size() == 1 ? "" : "s");
        if (!summary.failures.isEmpty()) {
            System.out.println("Failed rows:");
            summary.failures.forEach(f -> System.out.println("  " + f));
        }

        if (reportPath != null) {
            List<String> header = noHeader || rows.isEmpty() ? null : rows.get(0);
            try (Writer out = Files.newBufferedWriter(reportPath, StandardCharsets.UTF_8)) {
                TestRenamer.writeReport(out, header, summary.results);
            }
            System.out.println("Report written to " + reportPath);
        }
    }

    /** The checked report path, or null when no report was asked for. -rf alone turns the report on. */
    Path reportPath(Path input) throws IOException {
        boolean hasReportFile = reportFile != null && !reportFile.trim().isEmpty();
        if (!report && !hasReportFile) return null;
        return checkReportPath(input, Paths.get(hasReportFile ? reportFile.trim() : DEFAULT_REPORT_FILE));
    }

    private static Path checkReportPath(Path input, Path report) throws IOException {
        Path absolute = report.toAbsolutePath().normalize();
        if (Files.isDirectory(absolute)) {
            throw new IllegalArgumentException("Report path is a folder, not a file: " + absolute);
        }
        Path parent = absolute.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IllegalArgumentException("Report folder does not exist: " + parent);
        }
        if (Files.exists(absolute) && Files.isSameFile(absolute, input)) {
            throw new IllegalArgumentException("Report file must not be the input CSV: " + absolute);
        }
        if (Files.exists(absolute) ? !Files.isWritable(absolute) : !Files.isWritable(parent)) {
            throw new IllegalArgumentException("Can't write the report to " + absolute);
        }
        return absolute;
    }
}
