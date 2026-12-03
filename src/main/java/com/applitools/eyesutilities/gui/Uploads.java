package com.applitools.eyesutilities.gui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Writes files uploaded from the page to a private temp folder for one run, so the child process
 * can be given a path, and deletes them once the run is over. Only flags the command declares as
 * file flags are accepted.
 */
final class Uploads implements AutoCloseable {

    /** Matches the page's limit; the request body limit leaves room for JSON escaping. */
    static final int MAX_FILE_CHARS = 5 * 1024 * 1024;

    private static final String DIR_PREFIX = "eyesutilities-upload-";
    private static final String DEFAULT_NAME = "upload.csv";
    private static final int MAX_NAME_LENGTH = 100;
    private static final boolean POSIX = FileSystems.getDefault().supportedFileAttributeViews().contains("posix");

    private static final Uploads NONE = new Uploads(null, Collections.<String, Path>emptyMap());

    private final Path dir_;
    private final Map<String, Path> paths_;

    private Uploads(Path dir, Map<String, Path> paths) {
        this.dir_ = dir;
        this.paths_ = paths;
    }

    static Uploads write(UtilityCommand command, Map<String, UtilityRequest.UploadedFile> files) throws IOException {
        if (files == null || files.isEmpty()) return NONE;
        for (Map.Entry<String, UtilityRequest.UploadedFile> e : files.entrySet()) {
            String flag = e.getKey();
            if (!command.fileFlags.contains(flag)) {
                throw new InvalidRequestException("-" + flag + " does not take a file for " + command.id + ".");
            }
            UtilityRequest.UploadedFile file = e.getValue();
            if (file == null || file.content == null) {
                throw new InvalidRequestException("The file for -" + flag + " is missing its contents.");
            }
            if (file.content.length() > MAX_FILE_CHARS) {
                throw new InvalidRequestException("The file for -" + flag + " is larger than 5 MB.");
            }
        }

        Path dir = POSIX
                ? Files.createTempDirectory(DIR_PREFIX, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
                // Windows: %TEMP% is already per-user and ACL'd to the owner.
                : Files.createTempDirectory(DIR_PREFIX);
        Uploads uploads = new Uploads(dir, new LinkedHashMap<String, Path>());
        try {
            for (Map.Entry<String, UtilityRequest.UploadedFile> e : files.entrySet()) {
                // One sub-folder per flag keeps the original file name without risking a clash.
                Path flagDir = Files.createDirectory(dir.resolve(e.getKey()));
                Path path = flagDir.resolve(safeName(e.getValue().name));
                Files.write(path, e.getValue().content.getBytes(StandardCharsets.UTF_8));
                uploads.paths_.put(e.getKey(), path);
            }
        } catch (IOException | RuntimeException ex) {
            uploads.close();
            throw ex;
        }
        return uploads;
    }

    /** Flag → path of the written file. */
    Map<String, Path> paths() {
        return Collections.unmodifiableMap(paths_);
    }

    /**
     * Keeps the user's file name (it shows in the log) but only as a plain name: no folders, no
     * characters a shell or the argsfile reader could trip on.
     */
    static String safeName(String name) {
        String n = name == null ? "" : name;
        n = n.substring(Math.max(n.lastIndexOf('/'), n.lastIndexOf('\\')) + 1);
        n = n.replaceAll("[^A-Za-z0-9._ -]", "_").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.length() > MAX_NAME_LENGTH) n = n.substring(n.length() - MAX_NAME_LENGTH);
        return n.isEmpty() ? DEFAULT_NAME : n;
    }

    @Override
    public void close() {
        if (dir_ == null) return;
        try (Stream<Path> walk = Files.walk(dir_)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try { Files.deleteIfExists(p); } catch (IOException ignored) { /* best effort */ }
            });
        } catch (IOException ignored) {
            // Already gone, or unreadable: nothing more we can do.
        }
    }
}
