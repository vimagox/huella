package co.vimagox.huella;

import javafx.stage.Window;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Sees a replay step by step, and may attach notes to each step's result: diagnostics, or a tool of the app's own.
 * Given to a replay with {@code Player.options().observer(...)}. One found with {@link java.util.ServiceLoader} (a file
 * {@code META-INF/services/co.vimagox.huella.Observer}) is made for a replay only when its script has an
 * {@code expect ... is} state the core does not check and the observer {@linkplain #states() answers}. Every method
 * runs on the UI thread and must return quickly; a failure in one is written as a note, never as the step's.
 */
public interface Observer {

    /**
     * When a replay starts: its script, the window it plays in, and its variables' values, secrets
     * ({@code secret1}...) and hidden typed text ({@code text1}...) included, so an observer can keep them out of what
     * it writes. Hold the window weakly, if at all.
     */
    default void started(Script script, Window window, Map<String, String> values) {
    }

    /**
     * Before the step at {@code index} (from 1, comments counted) runs. In a recording ({@code RecordingBar.observe}),
     * as each step is recorded, and with 0 and no step when recording starts.
     */
    default void before(int index, Step step) {
    }

    /**
     * After it ran, passed or not, one turn of the UI thread later (so what the step posted with {@code runLater} has
     * run): notes to attach to its result. A {@linkplain Note#failing failing} note fails a step that passed.
     */
    default List<Note> after(int index, Step step, boolean passed) {
        return Collections.emptyList();
    }

    /** When the replay is over, with its report. An observer made for this replay lets go of what it holds here. */
    default void finished(Report report) {
    }

    /** The {@code expect ... is} states this observer answers beyond the core's, as {@code released}. */
    default Set<String> states() {
        return Collections.emptySet();
    }

    /**
     * Answers {@code expect target is state}, now or later; null when not this observer's to answer. The target's
     * variables are resolved.
     */
    default CompletableFuture<Answer> expect(Target target, String state) {
        return null;
    }

    /** What an observer says of an expectation: it holds, it does not and why, or it cannot be checked here. */
    final class Answer {

        /** The three outcomes. */
        public enum Kind {
            HOLDS, FAILS, NOT_CHECKED
        }

        private final Kind kind;
        private final Note note;

        private Answer(Kind kind, Note note) {
            this.kind = kind;
            this.note = note;
        }

        /** It holds; {@code note}, if not null, goes on the step's result. */
        public static Answer holds(String note) {
            return new Answer(Kind.HOLDS, note == null ? null : Note.of(note));
        }

        public static Answer holds(Note note) {
            return new Answer(Kind.HOLDS, note);
        }

        /** It does not hold: the step fails with {@code reason}. */
        public static Answer fails(String reason) {
            return new Answer(Kind.FAILS, Note.of(Objects.requireNonNull(reason)));
        }

        /** It does not hold: the step fails with the note's text, and the note goes on the step's result. */
        public static Answer fails(Note note) {
            return new Answer(Kind.FAILS, Objects.requireNonNull(note));
        }

        /** It cannot be told here: the step is not checked, does not fail the run, and says why. */
        public static Answer notChecked(String reason) {
            return new Answer(Kind.NOT_CHECKED, Note.of(Objects.requireNonNull(reason)));
        }

        public static Answer notChecked(Note note) {
            return new Answer(Kind.NOT_CHECKED, Objects.requireNonNull(note));
        }

        public Kind kind() {
            return kind;
        }

        /** The note, the reason it failed, or why it was not checked; null for a bare holds. */
        public Note note() {
            return note;
        }

        /** The note's text, or null. */
        public String text() {
            return note == null ? null : note.text();
        }
    }
}
