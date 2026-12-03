package com.applitools.eyesutilities.utils;

import org.junit.Test;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class CsvWriterTest {

    @Test
    public void shouldLeavePlainCellUnquoted() {
        assertEquals("Login test", CsvWriter.escape("Login test"));
    }

    @Test
    public void shouldQuoteCellWithComma() {
        assertEquals("\"Cart, empty\"", CsvWriter.escape("Cart, empty"));
    }

    @Test
    public void shouldDoubleQuotesInsideQuotedCell() {
        assertEquals("\"say \"\"hi\"\"\"", CsvWriter.escape("say \"hi\""));
    }

    @Test
    public void shouldQuoteCellWithEdgeWhitespace() {
        assertEquals("\" padded\"", CsvWriter.escape(" padded"));
    }

    @Test
    public void shouldWriteNullAsEmptyCell() {
        assertEquals("", CsvWriter.escape(null));
    }

    @Test
    public void shouldRoundTripThroughCsvReader() throws IOException {
        List<String> row = Arrays.asList("Cart, empty", "say \"hi\"", "line\nbreak", "", "plain");
        StringWriter out = new StringWriter();
        CsvWriter.writeRow(out, row);
        assertEquals(Collections.singletonList(row), CsvReader.read(new StringReader(out.toString())));
    }
}
