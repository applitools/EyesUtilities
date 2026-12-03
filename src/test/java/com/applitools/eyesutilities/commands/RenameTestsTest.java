package com.applitools.eyesutilities.commands;

import com.beust.jcommander.JCommander;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;

import static org.junit.Assert.*;

/** Report-path checks run before any rename, so these never reach the network. */
public class RenameTestsTest {

    @Rule
    public TemporaryFolder tmp = new TemporaryFolder();

    private File csv() throws Exception {
        File f = tmp.newFile("renames.csv");
        Files.write(f.toPath(), Collections.singletonList("Login,Sign in,Checkout Web"), StandardCharsets.UTF_8);
        return f;
    }

    private static RenameTests command(String... args) {
        RenameTests command = new RenameTests();
        JCommander.newBuilder().addObject(command).build().parse(args);
        return command;
    }

    @Test
    public void shouldRejectReportInMissingFolderBeforeRenaming() throws Exception {
        String report = new File(tmp.getRoot(), "missing/report.csv").getPath();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> command("-k", "key", "-nh", "-f", csv().getPath(), "-rf", report).run());
        assertTrue(e.getMessage().contains("Report folder does not exist"));
    }

    @Test
    public void shouldRejectReportThatWouldOverwriteTheInput() throws Exception {
        String input = csv().getPath();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> command("-k", "key", "-nh", "-f", input, "-rf", input).run());
        assertTrue(e.getMessage().contains("must not be the input CSV"));
    }

    @Test
    public void shouldRejectReportPathThatIsAFolder() throws Exception {
        String folder = tmp.newFolder("out").getPath();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> command("-k", "key", "-nh", "-f", csv().getPath(), "-rf", folder).run());
        assertTrue(e.getMessage().contains("is a folder"));
    }

    @Test
    public void shouldWriteNoReportByDefault() throws Exception {
        File input = csv();
        assertNull(command("-k", "key", "-f", input.getPath()).reportPath(input.toPath()));
    }

    @Test
    public void shouldWriteTheReportToTheDefaultFileWithR() throws Exception {
        File input = csv();
        Path report = command("-k", "key", "-f", input.getPath(), "-r").reportPath(input.toPath());
        assertEquals(Paths.get(RenameTests.DEFAULT_REPORT_FILE).toAbsolutePath().normalize(), report);
    }

    @Test
    public void shouldWriteTheReportToTheGivenFileWithRf() throws Exception {
        File input = csv();
        File custom = new File(tmp.getRoot(), "custom.csv");
        Path report = command("-k", "key", "-f", input.getPath(), "-rf", custom.getPath()).reportPath(input.toPath());
        assertEquals(custom.toPath().toAbsolutePath().normalize(), report);
    }
}
