package co.vimagox.huella;

import org.junit.Test;

import java.io.StringReader;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class TableTest {

    private static Map<String, String> row(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    public void csvReadsQuotesSeparatorsAndNewLines() throws Exception {
        Table t = Table.csv(new StringReader("﻿name,note,weight\r\n"
                + "Pears,\"ripe, sweet\",12.5\r\n"
                + "\"Ana \"\"the\"\" Pérez\",\"two\nlines\",\r\n"
                + "\n"
                + "x,${not a variable},0"));
        assertEquals(Arrays.asList("name", "note", "weight"), t.columns());
        assertEquals(Arrays.asList(
                row("name", "Pears", "note", "ripe, sweet", "weight", "12.5"),
                row("name", "Ana \"the\" Pérez", "note", "two\nlines", "weight", ""),
                row("name", "x", "note", "${not a variable}", "weight", "0")), t.rows());
        assertEquals(t, Table.csv("name;note;weight\nPears;ripe, sweet;12.5\n\"Ana \"\"the\"\" Pérez\";"
                + "\"two\nlines\";\nx;${not a variable};0\n", ';'));
    }

    @Test
    public void aTableIsBuiltOrMadeFromMaps() {
        Table built = Table.columns("food", "weight").row("Pears", "1").row("Plums", "2").build();
        assertEquals(built, Table.of(Arrays.asList(row("food", "Pears", "weight", "1"),
                row("food", "Plums", "weight", "2"))));
    }

    @Test
    public void badTablesSayWhere() {
        bad(() -> Table.csv("name,weight\nPears\n"), "row 1: 1 values for 2 columns [name, weight]");
        bad(() -> Table.csv("name,the weight\n"), "line 1: not a variable name: \"the weight\"");
        bad(() -> Table.csv("name,name\n"), "line 1: the column name is given twice");
        bad(() -> Table.csv("name\n\"open\n"), "line 2: a quoted value not closed");
        bad(() -> Table.csv("name\nab\"c\n"), "line 2: a quote inside a value that is not quoted");
        bad(() -> Table.csv("name\n\"a\"b\n"), "line 2: text after a quoted value");
        bad(() -> Table.csv(""), "line 1: a CSV table needs a header");
        bad(() -> Table.columns("a").row("1", "2"), "row 1: 2 values for 1 columns [a]");
        bad(() -> Table.of(Arrays.asList(row("a", "1"), row("b", "2"))), "row 1 has no b");
    }

    private static void bad(Runnable r, String message) {
        try {
            r.run();
            fail("no error: " + message);
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().startsWith(message));
        }
    }
}
