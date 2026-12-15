package co.vimagox.huella.diagnostics;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Something the app did that no one saw: an exception that reached no one, or the UI thread blocked. Its frames are
 * code and always kept; an exception's message may hold what a person typed, so it is kept apart and written only
 * when asked for ({@link Diagnostics.Options#messages(boolean)}), with secrets replaced by their names.
 */
public final class Finding {

    /** What was found. */
    public enum Kind {
        /** An exception no handler of the app's caught: on the UI thread, in a thread, or in a watched task. */
        EXCEPTION,
        /** The UI thread blocked longer than the threshold. */
        STALL
    }

    static final int FRAMES = 6;

    private final Kind kind;
    private final int step;
    private final String where;
    private final String type;
    private final String message;
    private final List<String> causes;
    private final List<StackTraceElement> frames;
    private final long millis;

    private Finding(Kind kind, int step, String where, String type, String message, List<String> causes,
                    StackTraceElement[] frames, long millis) {
        this.kind = kind;
        this.step = step;
        this.where = where;
        this.type = type;
        this.message = message;
        this.causes = Collections.unmodifiableList(causes);
        this.frames = Collections.unmodifiableList(Arrays.asList(frames));
        this.millis = millis;
    }

    static Finding exception(int step, String where, Throwable e) {
        List<String> causes = new ArrayList<>();
        for (Throwable c = e.getCause(); c != null && c != e && causes.size() < 5; c = c.getCause()) {
            causes.add(c.getClass().getName());
        }
        return new Finding(Kind.EXCEPTION, step, where, e.getClass().getName(), e.getMessage(), causes,
                e.getStackTrace(), 0);
    }

    static Finding stall(int step, long millis, StackTraceElement[] sample) {
        return new Finding(Kind.STALL, step, "the UI thread", null, null, Collections.<String>emptyList(),
                sample == null ? new StackTraceElement[0] : sample, millis);
    }

    public Kind kind() {
        return kind;
    }

    /** The replay's step it happened in (from 1), or 0 outside a replay. */
    public int step() {
        return step;
    }

    /** Where it happened: "the UI thread", "thread "worker-1"", "a background task". */
    public String where() {
        return where;
    }

    /** The exception's class, or null for a stall. */
    public String type() {
        return type;
    }

    /** The exception's message, which may hold typed text: shown only on request. Null for a stall. */
    public String message() {
        return message;
    }

    /** The UI thread's frames when it stalled, or the exception's, top first. */
    public List<StackTraceElement> frames() {
        return frames;
    }

    /** How long the UI thread was blocked; 0 for an exception. */
    public long millis() {
        return millis;
    }

    /** For a stall: the app's frame it blocked in, or null when it was JavaFX's own work. */
    public StackTraceElement owner() {
        return Frames.owner(frames);
    }

    /** As a report writes it, messages hidden. */
    @Override
    public String toString() {
        return text(false, Collections.<String, String>emptyMap());
    }

    /** As a report writes it: with the message if {@code messages}, each of {@code hidden}'s values by its name. */
    String text(boolean messages, Map<String, String> hidden) {
        StringBuilder b = new StringBuilder();
        if (kind == Kind.STALL) {
            StackTraceElement owner = owner();
            b.append("the UI thread was blocked ").append(millis).append(" ms, ")
                    .append(owner != null ? "in " + Frames.text(owner) : frames.isEmpty() ? "no sample of it"
                            : "in JavaFX's own work (layout, CSS or rendering)")
                    .append("; a JFR recording shows why: jcmd ").append(Pid.text())
                    .append(" JFR.start duration=60s filename=stall.jfr");
            return b.toString();
        }
        b.append("an exception no one caught, in ").append(where).append(": ").append(type);
        if (message != null) {
            b.append(messages ? ": " + hide(message, hidden) : " (message hidden)");
        }
        for (String c : causes) {
            b.append(", caused by ").append(c);
        }
        // the top frame and the app's; each run of the JDK's, JavaFX's or Huella's folded into one line
        int shown = 0;
        int folded = 0;
        for (int i = 0; i < frames.size() && shown < FRAMES; i++) {
            StackTraceElement f = frames.get(i);
            if (i > 0 && (Frames.platform(f) || Frames.huella(f))) {
                folded++;
                continue;
            }
            if (folded > 0) {
                b.append("\n  ... ").append(folded).append(folded == 1 ? " frame" : " frames")
                        .append(" of the JDK, JavaFX or Huella");
                folded = 0;
            }
            b.append("\n  at ").append(Frames.text(f));
            shown++;
        }
        return b.toString();
    }

    /**
     * As fields: kind "exception" (where, class, frame, message only if {@code messages}) or "stall" (millis, frame,
     * owner "app" or "javafx").
     */
    Map<String, Object> fields(boolean messages, Map<String, String> hidden) {
        Map<String, Object> f = new LinkedHashMap<>();
        StackTraceElement owner = owner();
        if (kind == Kind.STALL) {
            f.put("kind", "stall");
            f.put("millis", millis);
            f.put("owner", owner != null ? "app" : frames.isEmpty() ? "unknown" : "javafx");
        } else {
            f.put("kind", "exception");
            f.put("where", where);
            f.put("class", type);
            if (messages && message != null) {
                f.put("message", hide(message, hidden));
            }
        }
        StackTraceElement frame = owner != null ? owner : frames.isEmpty() ? null : frames.get(0);
        if (frame != null) {
            f.put("frame", Frames.text(frame));
        }
        if (step > 0) {
            f.put("step", step);
        }
        return f;
    }

    static String hide(String text, Map<String, String> hidden) {
        String t = text;
        for (Map.Entry<String, String> e : hidden.entrySet()) {
            if (!e.getValue().isEmpty()) {
                t = t.replace(e.getValue(), "${" + e.getKey() + "}");
            }
        }
        return t;
    }
}
