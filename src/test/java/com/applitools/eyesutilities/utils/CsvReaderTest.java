package com.applitools.eyesutilities.utils;

import org.junit.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class CsvReaderTest {

    private static List<List<String>> read(String csv) throws IOException {
        return CsvReader.read(new StringReader(csv));
    }

    @Test
    public void shouldSplitRowsAndColumns() throws IOException {
        assertEquals(Arrays.asList(Arrays.asList("a", "b"), Arrays.asList("c", "d")), read("a,b\nc,d\n"));
    }

    @Test
    public void shouldHandleWindowsLineEndings() throws IOException {
        assertEquals(Arrays.asList(Arrays.asList("a", "b"), Arrays.asList("c", "d")), read("a,b\r\nc,d\r\n"));
    }

    @Test
    public void shouldKeepCommasInsideQuotedField() throws IOException {
        assertEquals(Collections.singletonList(Arrays.asList("Cart, empty", "x")), read("\"Cart, empty\",x"));
    }

    @Test
    public void shouldUnescapeDoubledQuotes() throws IOException {
        assertEquals(Collections.singletonList(Arrays.asList("say \"hi\"", "x")), read("\"say \"\"hi\"\"\",x"));
    }

    @Test
    public void shouldKeepEmptyTrailingColumn() throws IOException {
        assertEquals(Collections.singletonList(Arrays.asList("a", "b", "c", "")), read("a,b,c,\n"));
    }

    @Test
    public void shouldSkipBlankLines() throws IOException {
        assertEquals(Arrays.asList(Collections.singletonList("a"), Collections.singletonList("b")), read("a\n\n\r\nb"));
    }

    @Test
    public void shouldIgnoreByteOrderMark() throws IOException {
        assertEquals(Collections.singletonList(Arrays.asList("old", "new")), read("﻿old,new"));
    }

    @Test
    public void shouldRejectUnterminatedQuote() {
        assertThrows(IOException.class, () -> read("\"abc,def"));
    }
}
