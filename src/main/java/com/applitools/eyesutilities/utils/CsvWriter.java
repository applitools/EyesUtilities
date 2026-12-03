package com.applitools.eyesutilities.utils;

import java.io.IOException;
import java.io.Writer;
import java.util.List;

/** Writes RFC 4180 CSV rows that {@link CsvReader} reads back unchanged. */
public final class CsvWriter {
    private static final String LINE_END = "\r\n";

    private CsvWriter() {}

    public static void writeRow(Writer out, List<String> cells) throws IOException {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) out.write(',');
            out.write(escape(cells.get(i)));
        }
        out.write(LINE_END);
    }

    /** Quotes a cell when it holds a comma, quote or line break, or has edge whitespace a reader might trim. */
    static String escape(String cell) {
        String value = cell == null ? "" : cell;
        boolean needsQuotes = value.indexOf(',') >= 0 || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0
                || (!value.isEmpty() && (Character.isWhitespace(value.charAt(0))
                    || Character.isWhitespace(value.charAt(value.length() - 1))));
        if (!needsQuotes) return value;
        return '"' + value.replace("\"", "\"\"") + '"';
    }
}
