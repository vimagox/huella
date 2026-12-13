package co.vimagox.huella;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** One run of a script per row of a {@link Table}: each row's values and its {@link Report}. */
public final class TableReport {

    /** One row and what came of it. */
    public static final class Row {
        private final int index;
        private final Map<String, String> values;
        private final Report report;

        Row(int index, Map<String, String> values, Report report) {
            this.index = index;
            this.values = values;
            this.report = report;
        }

        /** The row's place in the table, from 1. */
        public int index() {
            return index;
        }

        public Map<String, String> values() {
            return values;
        }

        public Report report() {
            return report;
        }
    }

    private final List<Row> rows;

    TableReport(List<Row> rows) {
        this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
    }

    public List<Row> rows() {
        return rows;
    }

    /** Whether every row passed. */
    public boolean passed() {
        for (Row r : rows) {
            if (!r.report.passed()) {
                return false;
            }
        }
        return true;
    }

    /** The rows that failed. */
    public List<Row> failures() {
        List<Row> failed = new ArrayList<>();
        for (Row r : rows) {
            if (!r.report.passed()) {
                failed.add(r);
            }
        }
        return failed;
    }

    /** One line per row: its values, and where and why it failed; then how many passed. */
    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        for (Row r : rows) {
            b.append(r.report.passed() ? "ok   " : "FAIL ").append("row ").append(r.index).append(' ')
                    .append(r.values);
            if (!r.report.passed()) {
                b.append(": step ").append(r.report.failure().index()).append(": ").append(r.report.reason());
            }
            b.append('\n');
        }
        b.append(rows.size() - failures().size()).append(" of ").append(rows.size()).append(" rows passed\n");
        return b.toString();
    }

    /** As JSON: {@code passed}, and {@code rows} with each row's index, values and report. */
    public String toJson() {
        StringBuilder b = new StringBuilder("{\"passed\":").append(passed()).append(",\"rows\":[");
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            b.append(i == 0 ? "" : ",").append("{\"index\":").append(r.index).append(",\"values\":{");
            int j = 0;
            for (Map.Entry<String, String> e : r.values.entrySet()) {
                b.append(j++ == 0 ? "" : ",").append(Report.json(e.getKey())).append(':')
                        .append(Report.json(e.getValue()));
            }
            b.append("},\"report\":").append(r.report.toJson()).append('}');
        }
        return b.append("]}").toString();
    }
}
