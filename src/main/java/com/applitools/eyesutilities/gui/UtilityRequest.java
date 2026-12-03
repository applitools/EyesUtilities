package com.applitools.eyesutilities.gui;

import java.util.List;
import java.util.Map;

/** Body of POST /api/run. `values` is keyed by CLI short flag (no dash). */
public final class UtilityRequest {
    public String command;
    public Map<String, Object> values;
    public List<String> urls;
    /** The view key for result commands, the API key for everything else. Never persisted. */
    public String key;
    /**
     * Files picked in the browser, keyed by CLI short flag. A browser can't reveal a picked file's
     * path, so the page sends the contents and the server writes them to a temp file (see Uploads).
     */
    public Map<String, UploadedFile> files;

    public static final class UploadedFile {
        /** The picked file's name, without any folder. */
        public String name;
        public String content;
    }
}
