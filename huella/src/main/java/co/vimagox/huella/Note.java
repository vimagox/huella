package co.vimagox.huella;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * What an {@link Observer} attached to a step: a sentence for people and, for tools and agents, the same as fields
 * (strings, numbers, booleans). A note may fail its step: the step's outcome becomes failed, the note's text its reason.
 */
public final class Note {

    private final String text;
    private final Map<String, Object> fields;
    private final boolean fails;

    private Note(String text, Map<String, Object> fields, boolean fails) {
        this.text = Objects.requireNonNull(text);
        for (Object v : fields.values()) {
            if (v != null && !(v instanceof String) && !(v instanceof Number) && !(v instanceof Boolean)) {
                throw new IllegalArgumentException("a note's field is a string, a number or a boolean: " + v);
            }
        }
        this.fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
        this.fails = fails;
    }

    /** A sentence alone. */
    public static Note of(String text) {
        return new Note(text, Collections.<String, Object>emptyMap(), false);
    }

    /** A sentence, and the same as fields. */
    public static Note of(String text, Map<String, Object> fields) {
        return new Note(text, fields, false);
    }

    /** A note that fails its step. */
    public static Note failing(String text, Map<String, Object> fields) {
        return new Note(text, fields, true);
    }

    public String text() {
        return text;
    }

    /** The note as fields, in order; empty for a sentence alone. In a report's JSON as one of a step's findings. */
    public Map<String, Object> fields() {
        return fields;
    }

    /** Whether it fails its step. */
    public boolean fails() {
        return fails;
    }

    @Override
    public String toString() {
        return text;
    }
}
