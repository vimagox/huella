package co.vimagox.huella;

import javafx.scene.image.Image;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * What a replay did: each step's outcome and, on the first step that failed, why and a picture of the window. The rest
 * of a script after a failure is not run. As text ({@link #toString()}) for people, as JSON ({@link #toJson()}) for
 * tools and agents.
 */
public final class Report {

    /** A step's outcome. */
    public enum Status {
        PASSED, FAILED, NOT_RUN
    }

    /** One step of the script and what came of it. */
    public static final class Result {
        private final int index;
        private final Step step;
        private final Status status;
        private final long millis;

        Result(int index, Step step, Status status, long millis) {
            this.index = index;
            this.step = step;
            this.status = status;
            this.millis = millis;
        }

        /** The step's place in the script, from 1, comments counted. */
        public int index() {
            return index;
        }

        public Step step() {
            return step;
        }

        public Status status() {
            return status;
        }

        /** How long the step took, waiting included. */
        public long millis() {
            return millis;
        }
    }

    private final List<Result> results;
    private final String reason;
    private final Image picture;

    Report(List<Result> results, String reason, Image picture) {
        this.results = Collections.unmodifiableList(new ArrayList<>(results));
        this.reason = reason;
        this.picture = picture;
    }

    /** Whether every step passed. */
    public boolean passed() {
        return reason == null;
    }

    /** Every step but comments, in order. */
    public List<Result> results() {
        return results;
    }

    /**
     * This report when every step passed; otherwise an {@link AssertionError} with the report as text, for a test:
     * {@code Player.play(script, stage).assertPassed()}.
     */
    public Report assertPassed() {
        if (!passed()) {
            throw new AssertionError(toString());
        }
        return this;
    }

    /** The step that failed, or null. */
    public Result failure() {
        for (Result r : results) {
            if (r.status == Status.FAILED) {
                return r;
            }
        }
        return null;
    }

    /** Why the replay stopped, or null when it passed. */
    public String reason() {
        return reason;
    }

    /** The window when the step failed, or null. */
    public Image picture() {
        return picture;
    }

    /** Writes the picture as a PNG; false when there is none. */
    public boolean writePicture(Path file) throws IOException {
        if (picture == null) {
            return false;
        }
        try (OutputStream out = Files.newOutputStream(file)) {
            Png.write(picture, out);
        }
        return true;
    }

    /** One line per step, then why it stopped. */
    @Override
    public String toString() {
        StringBuilder b = new StringBuilder();
        for (Result r : results) {
            b.append(r.status == Status.PASSED ? "ok   " : r.status == Status.FAILED ? "FAIL " : "--   ")
                    .append(String.format("%3d  ", r.index)).append(r.step).append('\n');
        }
        Result f = failure();
        b.append(f == null ? "passed" : "failed at step " + f.index + ": " + reason).append('\n');
        return b.toString();
    }

    /** The report as JSON: {@code passed}, {@code failedAt}, {@code reason}, and {@code steps} with each outcome. */
    public String toJson() {
        Result f = failure();
        StringBuilder b = new StringBuilder("{\"passed\":").append(passed());
        if (f != null) {
            b.append(",\"failedAt\":").append(f.index).append(",\"step\":").append(json(f.step.toString()))
                    .append(",\"reason\":").append(json(reason));
        }
        b.append(",\"steps\":[");
        for (int i = 0; i < results.size(); i++) {
            Result r = results.get(i);
            b.append(i == 0 ? "" : ",").append("{\"index\":").append(r.index).append(",\"step\":")
                    .append(json(r.step.toString())).append(",\"status\":")
                    .append(json(r.status.name().toLowerCase(java.util.Locale.ROOT))).append(",\"millis\":")
                    .append(r.millis).append('}');
        }
        return b.append("]}").toString();
    }

    static String json(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
            }
        }
        return b.append('"').toString();
    }
}
