package com.applitools.eyesutilities.utils;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal RFC 4180 CSV reader: comma separated, fields may be wrapped in double quotes, and a
 * quoted field may contain commas, line breaks and escaped quotes (""). Blank lines are skipped
 * and a leading UTF-8 byte order mark (as written by Excel) is ignored.
 */
public final class CsvReader {
    private static final char BOM = '﻿';

    private CsvReader() {}

    public static List<List<String>> read(Reader source) throws IOException {
        // mark/reset gives one character of look-ahead for "" escapes and \r\n line ends.
        Reader reader = source.markSupported() ? source : new BufferedReader(source);
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        boolean fieldWasQuoted = false;
        boolean first = true;
        int c;
        while ((c = reader.read()) != -1) {
            char ch = (char) c;
            if (first) {
                first = false;
                if (ch == BOM) continue;
            }
            if (inQuotes) {
                if (ch == '"') {
                    reader.mark(1);
                    int next = reader.read();
                    if (next == '"') {
                        field.append('"');
                    } else {
                        inQuotes = false;
                        if (next == -1) break;
                        reader.reset();
                    }
                } else {
                    field.append(ch);
                }
            } else if (ch == '"' && field.length() == 0 && !fieldWasQuoted) {
                inQuotes = true;
                fieldWasQuoted = true;
            } else if (ch == ',') {
                row.add(field.toString());
                field.setLength(0);
                fieldWasQuoted = false;
            } else if (ch == '\r' || ch == '\n') {
                if (ch == '\r') {
                    reader.mark(1);
                    int next = reader.read();
                    if (next != '\n' && next != -1) reader.reset();
                }
                endRow(rows, row, field, fieldWasQuoted);
                row = new ArrayList<>();
                fieldWasQuoted = false;
            } else {
                field.append(ch);
            }
        }
        if (inQuotes) throw new IOException("CSV ends inside a quoted field.");
        endRow(rows, row, field, fieldWasQuoted);
        return rows;
    }

    private static void endRow(List<List<String>> rows, List<String> row, StringBuilder field, boolean fieldWasQuoted) {
        boolean blankLine = row.isEmpty() && field.length() == 0 && !fieldWasQuoted;
        if (!blankLine) {
            row.add(field.toString());
            rows.add(row);
        }
        field.setLength(0);
    }
}
