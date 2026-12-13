package co.vimagox.huella;

import co.vimagox.huella.format.Templates;

import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Rows of values for a script's variables: each column is a variable, each row one run. Values are taken as they are:
 * a {@code ${...}} in a value is text, not another variable. Immutable.
 */
public final class Table {

    private final List<String> columns;
    private final List<Map<String, String>> rows;

    private Table(List<String> columns, List<Map<String, String>> rows) {
        this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
        List<Map<String, String>> copy = new ArrayList<>();
        for (Map<String, String> row : rows) {
            copy.add(Collections.unmodifiableMap(new LinkedHashMap<>(row)));
        }
        this.rows = Collections.unmodifiableList(copy);
    }

    /** A table with these columns, to add rows to with {@link Builder#row}. */
    public static Builder columns(String... columns) {
        return new Builder(Arrays.asList(columns));
    }

    /** A table from maps of variable to value; the columns are every name in them, in the order first seen. */
    public static Table of(List<Map<String, String>> rows) {
        Set<String> names = new LinkedHashSet<>();
        for (Map<String, String> row : rows) {
            names.addAll(row.keySet());
        }
        Builder b = new Builder(new ArrayList<>(names));
        for (Map<String, String> row : rows) {
            String[] values = new String[b.columns.size()];
            for (int i = 0; i < values.length; i++) {
                String v = row.get(b.columns.get(i));
                if (v == null) {
                    throw new IllegalArgumentException("row " + (b.rows.size() + 1) + " has no "
                            + b.columns.get(i));
                }
                values[i] = v;
            }
            b.row(values);
        }
        return b.build();
    }

    /** A table from CSV: a header of variable names, then one line per row; fields may be quoted ("a, ""b"""). */
    public static Table csv(String text) {
        return csv(text, ',');
    }

    /** A table from CSV with another separator, such as {@code ';'} or a tab. */
    public static Table csv(String text, char separator) {
        List<List<String>> records = new Csv(text, separator).records();
        if (records.isEmpty()) {
            throw new IllegalArgumentException("line 1: a CSV table needs a header of variable names");
        }
        List<String> header = records.get(0);
        Builder b;
        try {
            b = new Builder(header);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("line 1: " + e.getMessage());
        }
        for (int r = 1; r < records.size(); r++) {
            List<String> record = records.get(r);
            if (record.size() != header.size()) {
                throw new IllegalArgumentException("row " + r + ": " + record.size() + " values for "
                        + header.size() + " columns " + header);
            }
            b.row(record.toArray(new String[0]));
        }
        return b.build();
    }

    public static Table csv(Reader reader) throws IOException {
        StringBuilder b = new StringBuilder();
        char[] buffer = new char[8192];
        for (int n; (n = reader.read(buffer)) > 0; ) {
            b.append(buffer, 0, n);
        }
        return csv(b.toString());
    }

    /** The variables, in order. */
    public List<String> columns() {
        return columns;
    }

    /** Each row: variable to value, in the columns' order. */
    public List<Map<String, String>> rows() {
        return rows;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Table && columns.equals(((Table) o).columns) && rows.equals(((Table) o).rows);
    }

    @Override
    public int hashCode() {
        return Objects.hash(columns, rows);
    }

    @Override
    public String toString() {
        return "Table" + columns + " x " + rows.size();
    }

    /** Makes a {@link Table}. */
    public static final class Builder {
        private final List<String> columns;
        private final List<Map<String, String>> rows = new ArrayList<>();

        private Builder(List<String> columns) {
            Set<String> seen = new LinkedHashSet<>();
            for (String c : columns) {
                if (!Templates.isName(c)) {
                    throw new IllegalArgumentException("not a variable name: \"" + c + "\"");
                }
                if (!seen.add(c)) {
                    throw new IllegalArgumentException("the column " + c + " is given twice");
                }
            }
            this.columns = new ArrayList<>(columns);
        }

        /** One more row: a value for each column, in order. */
        public Builder row(String... values) {
            if (values.length != columns.size()) {
                throw new IllegalArgumentException("row " + (rows.size() + 1) + ": " + values.length
                        + " values for " + columns.size() + " columns " + columns);
            }
            Map<String, String> row = new LinkedHashMap<>();
            for (int i = 0; i < values.length; i++) {
                row.put(columns.get(i), Objects.requireNonNull(values[i], "a value"));
            }
            rows.add(row);
            return this;
        }

        public Table build() {
            return new Table(columns, rows);
        }
    }

    /** RFC 4180 records: quoted fields may hold the separator, new lines and doubled quotes. */
    private static final class Csv {
        private final String text;
        private final char separator;
        private int i;
        private int line = 1;

        Csv(String text, char separator) {
            this.text = text.startsWith("﻿") ? text.substring(1) : text;
            this.separator = separator;
        }

        List<List<String>> records() {
            List<List<String>> records = new ArrayList<>();
            while (i < text.length()) {
                List<String> record = record();
                boolean blank = record.size() == 1 && record.get(0).isEmpty();
                if (!blank) {
                    records.add(record);
                }
            }
            return records;
        }

        private List<String> record() {
            List<String> fields = new ArrayList<>();
            while (true) {
                fields.add(field());
                if (i >= text.length()) {
                    return fields;
                }
                char c = text.charAt(i);
                if (c == separator) {
                    i++;
                } else {
                    // the end of the line: \n, \r\n or \r
                    i += c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n' ? 2 : 1;
                    line++;
                    return fields;
                }
            }
        }

        private String field() {
            StringBuilder b = new StringBuilder();
            if (i < text.length() && text.charAt(i) == '"') {
                int start = line;
                i++;
                while (true) {
                    if (i >= text.length()) {
                        throw new IllegalArgumentException("line " + start + ": a quoted value not closed with \"");
                    }
                    char c = text.charAt(i++);
                    if (c == '"') {
                        if (i < text.length() && text.charAt(i) == '"') {
                            b.append('"');
                            i++;
                        } else {
                            break;
                        }
                    } else {
                        if (c == '\n') {
                            line++;
                        }
                        b.append(c);
                    }
                }
                if (i < text.length() && text.charAt(i) != separator && text.charAt(i) != '\n'
                        && text.charAt(i) != '\r') {
                    throw new IllegalArgumentException("line " + line + ": text after a quoted value");
                }
                return b.toString();
            }
            while (i < text.length()) {
                char c = text.charAt(i);
                if (c == separator || c == '\n' || c == '\r') {
                    break;
                }
                if (c == '"') {
                    throw new IllegalArgumentException("line " + line + ": a quote inside a value that is not quoted");
                }
                b.append(c);
                i++;
            }
            return b.toString();
        }
    }
}
