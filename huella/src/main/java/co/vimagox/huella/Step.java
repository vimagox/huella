package co.vimagox.huella;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One thing a person did, or one thing to wait for or check: a kind, its target, a word ({@code on}, {@code path},
 * {@code enabled}...), its values, and options. Values may hold variables ({@code ${name}}); they are resolved when the
 * step is played, not here. Immutable.
 */
public final class Step {

    /** The kinds of step, each with its keyword in a script. */
    public enum Kind {
        PRESS, SET, TOGGLE, CHOOSE, SLIDE, SELECT, OPEN, CLOSE, KEY, WAIT, EXPECT,
        /** A comment line, kept in its place among the steps; never played. */
        COMMENT;

        /** The keyword a script writes. */
        public String keyword() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** What {@code choose ... path} joins the parts of a path with. */
    public static final String PATH_SEPARATOR = " › ";

    /** The states a {@code wait} step waits for. */
    public static final List<String> WAIT_STATES = Collections.unmodifiableList(Arrays.asList(
            "visible", "hidden", "enabled", "disabled", "focused", "ready"));

    /**
     * The states an {@code expect ... is} step checks: the core's, and {@link #OBSERVED_STATES}, which an
     * {@link Observer} answers.
     */
    public static final List<String> EXPECT_STATES;

    /** The states an {@link Observer} answers, not the core: {@code released}, a closed window gone from memory. */
    public static final List<String> OBSERVED_STATES = Collections.unmodifiableList(Arrays.asList("released"));

    static {
        List<String> states = new ArrayList<>(WAIT_STATES);
        states.addAll(Arrays.asList("checked", "unchecked", "empty"));
        states.addAll(OBSERVED_STATES);
        EXPECT_STATES = Collections.unmodifiableList(states);
    }

    private final Kind kind;
    private final Target target;
    private final String word;
    private final List<String> values;
    private final Map<String, String> options;

    private Step(Kind kind, Target target, String word, List<String> values, Map<String, String> options) {
        this.kind = kind;
        this.target = target;
        this.word = word;
        this.values = values;
        this.options = options;
    }

    private static Step of(Kind kind, Target target, String word, String... values) {
        if (kind != Kind.COMMENT && kind != Kind.KEY) {
            Objects.requireNonNull(target, "the target of a " + kind.keyword() + " step");
        }
        for (String v : values) {
            Objects.requireNonNull(v, "a value of a " + kind.keyword() + " step");
        }
        return new Step(kind, target, word, Collections.unmodifiableList(new ArrayList<>(Arrays.asList(values))),
                Collections.<String, String>emptyMap());
    }

    public static Step press(Target target) {
        return of(Kind.PRESS, target, null);
    }

    public static Step set(Target target, String value) {
        return of(Kind.SET, target, null, value);
    }

    public static Step toggle(Target target, boolean on) {
        return of(Kind.TOGGLE, target, on ? "on" : "off");
    }

    public static Step choose(Target target, String item) {
        return of(Kind.CHOOSE, target, null, item);
    }

    /** Choose an item by its path from the top, as in a tree: {@code choosePath(t, "Food", "Fruit", "Pears")}. */
    public static Step choosePath(Target target, String... parts) {
        if (parts.length == 0) {
            throw new IllegalArgumentException("a path has at least one part");
        }
        return of(Kind.CHOOSE, target, "path", join(parts));
    }

    /** Slide to a value: a number, or a variable. */
    public static Step slide(Target target, String value) {
        return of(Kind.SLIDE, target, null, value);
    }

    public static Step slide(Target target, double value) {
        return slide(target, number(value));
    }

    /** Select the rows with these keys (the text of their first column); none clears the selection. */
    public static Step select(Target target, String... rows) {
        return of(Kind.SELECT, target, null, rows);
    }

    public static Step open(Target target) {
        return of(Kind.OPEN, target, null);
    }

    public static Step close(Target target) {
        return of(Kind.CLOSE, target, null);
    }

    /** A shortcut such as {@code "Ctrl+S"}, on a target or (null) on the focused window. */
    public static Step key(String keys, Target on) {
        return of(Kind.KEY, on, null, keys);
    }

    /** Wait until the target is in a state of {@link #WAIT_STATES}. */
    public static Step waitFor(Target target, String state) {
        return of(Kind.WAIT, target, state(state, WAIT_STATES, "wait"));
    }

    /** Expect the target to show this text. */
    public static Step expectShows(Target target, String text) {
        return of(Kind.EXPECT, target, "shows", text);
    }

    /** Expect the target to be in a state of {@link #EXPECT_STATES}. */
    public static Step expectIs(Target target, String state) {
        return of(Kind.EXPECT, target, state(state, EXPECT_STATES, "expect"));
    }

    /** A comment, one line. */
    public static Step comment(String text) {
        if (text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("a comment is one line");
        }
        return of(Kind.COMMENT, null, null, text);
    }

    private static String state(String state, List<String> known, String kind) {
        if (!known.contains(state)) {
            throw new IllegalArgumentException("a " + kind + " step's state is one of " + known + ": " + state);
        }
        return state;
    }

    private static String join(String... parts) {
        StringBuilder b = new StringBuilder();
        for (String p : parts) {
            if (b.length() > 0) {
                b.append(PATH_SEPARATOR);
            }
            b.append(p);
        }
        return b.toString();
    }

    private static String number(double value) {
        return value == Math.rint(value) && !Double.isInfinite(value) ? Long.toString((long) value)
                : Double.toString(value);
    }

    /** {@code step} with another target and other values, its variables replaced: what is played. */
    static Step resolved(Step step, Target target, List<String> values) {
        return new Step(step.kind, target, step.word, Collections.unmodifiableList(new ArrayList<>(values)),
                step.options);
    }

    /** This step with one more option ({@code within "5s"}, {@code by "robot"}); a name already there is replaced. */
    public Step with(String name, String value) {
        if (!name.matches("[a-z][a-z0-9-]*")) {
            throw new IllegalArgumentException("an option's name is a lower-case word: " + name);
        }
        if (kind == Kind.COMMENT) {
            throw new IllegalArgumentException("a comment has no options");
        }
        Map<String, String> more = new LinkedHashMap<>(options);
        more.put(name, Objects.requireNonNull(value, "an option's value"));
        return new Step(kind, target, word, values, Collections.unmodifiableMap(more));
    }

    public Kind kind() {
        return kind;
    }

    /** The target; null for a comment and for a key on the focused window. */
    public Target target() {
        return target;
    }

    /**
     * The word that qualifies the step: {@code on}/{@code off} for toggle, {@code path} for a choose by path,
     * {@code shows} or a state for expect, a state for wait; null otherwise.
     */
    public String word() {
        return word;
    }

    /** The values: one for most steps, any number for select (the rows), none for press, open and close. */
    public List<String> values() {
        return values;
    }

    /** The only value, or null when the step has none. */
    public String value() {
        return values.isEmpty() ? null : values.get(0);
    }

    /** The parts of a {@code choose ... path} step's path. */
    public List<String> path() {
        if (!"path".equals(word)) {
            throw new IllegalStateException("not a choose by path: " + this);
        }
        return Collections.unmodifiableList(Arrays.asList(values.get(0).split(java.util.regex.Pattern.quote(PATH_SEPARATOR), -1)));
    }

    /** The options, in the order they were written. */
    public Map<String, String> options() {
        return options;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof Step)) {
            return false;
        }
        Step s = (Step) o;
        return kind == s.kind && Objects.equals(target, s.target) && Objects.equals(word, s.word)
                && values.equals(s.values) && options.equals(s.options);
    }

    @Override
    public int hashCode() {
        return Objects.hash(kind, target, word, values, options);
    }

    /** The step as a script writes it, on one line. */
    @Override
    public String toString() {
        return co.vimagox.huella.format.ScriptFormat.write(this);
    }
}
