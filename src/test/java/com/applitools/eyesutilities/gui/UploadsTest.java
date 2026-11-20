package com.applitools.eyesutilities.gui;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Collections;
import java.util.Map;

import static org.junit.Assert.*;

public class UploadsTest {

    private static Map<String, UtilityRequest.UploadedFile> file(String flag, String name, String content) {
        UtilityRequest.UploadedFile f = new UtilityRequest.UploadedFile();
        f.name = name;
        f.content = content;
        return Collections.singletonMap(flag, f);
    }

    @Test
    public void shouldWriteContentUnderTheOriginalName() throws Exception {
        try (Uploads u = Uploads.write(UtilityCommand.RENAME_TESTS, file("f", "renames.csv", "a,b,c\n"))) {
            Path p = u.paths().get("f");
            assertEquals("renames.csv", p.getFileName().toString());
            assertEquals("a,b,c\n", new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
        }
    }

    @Test
    public void shouldDeleteTheFilesOnClose() throws Exception {
        Uploads u = Uploads.write(UtilityCommand.RENAME_TESTS, file("f", "renames.csv", "x"));
        Path p = u.paths().get("f");
        u.close();
        assertFalse(Files.exists(p));
        assertFalse(Files.exists(p.getParent().getParent()));
    }

    @Test
    public void shouldKeepUploadsPrivateToTheUser() throws Exception {
        if (!FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) return;
        try (Uploads u = Uploads.write(UtilityCommand.RENAME_TESTS, file("f", "renames.csv", "x"))) {
            Path root = u.paths().get("f").getParent().getParent();
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(root)));
        }
    }

    @Test
    public void shouldWriteNothingWhenNoFilesAreSent() throws Exception {
        try (Uploads u = Uploads.write(UtilityCommand.RENAME_TESTS, null)) {
            assertTrue(u.paths().isEmpty());
        }
    }

    @Test
    public void shouldRejectAFileForAFlagThatTakesNone() {
        assertThrows(InvalidRequestException.class,
                () -> Uploads.write(UtilityCommand.RENAME_TESTS, file("r", "report.csv", "x")));
    }

    @Test
    public void shouldRejectAFileWithoutContent() {
        assertThrows(InvalidRequestException.class,
                () -> Uploads.write(UtilityCommand.RENAME_TESTS, file("f", "renames.csv", null)));
    }

    @Test
    public void shouldStripFoldersFromTheName() {
        assertEquals("renames.csv", Uploads.safeName("../../etc/renames.csv"));
        assertEquals("renames.csv", Uploads.safeName("C:\\Users\\me\\renames.csv"));
    }

    @Test
    public void shouldReplaceUnsafeCharactersInTheName() {
        assertEquals("a_b_.csv", Uploads.safeName("a\nb#.csv"));
    }

    @Test
    public void shouldFallBackToADefaultName() {
        assertEquals("upload.csv", Uploads.safeName(""));
        assertEquals("upload.csv", Uploads.safeName(".."));
        assertEquals("upload.csv", Uploads.safeName(null));
    }
}
