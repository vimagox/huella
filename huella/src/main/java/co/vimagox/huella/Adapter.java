package co.vimagox.huella;

import javafx.scene.Node;

import java.util.List;

/**
 * What Huella knows of controls it does not know by itself: a component library's composite components. An adapter
 * is found with {@link java.util.ServiceLoader} (a line in {@code META-INF/services/co.vimagox.huella.Adapter}). Each
 * method answers for the nodes the adapter knows and gives the default for any other node, so that the next adapter,
 * or the standard way, answers. Every method is called on the UI thread.
 */
public interface Adapter {

    /** The role word a target names {@code node} by ({@code picker}, {@code sidebar}), or null when not known. */
    default String role(Node node) {
        return null;
    }

    /**
     * The text that names {@code node} with its role, as {@code "Save"} in {@code button "Save"}, for a node this
     * adapter gives a role; null when it has none, as for a field whose text is its value.
     */
    default String text(Node node) {
        return null;
    }

    /**
     * The app's own nodes inside {@code node} that can be targets, or null when not known. Empty when {@code node} is
     * one target whose parts are its own: a step names it, never a part.
     */
    default List<Node> children(Node node) {
        return null;
    }

    /** Whether {@code node} holds a secret, never to be recorded. Asked for a node and each of its parents. */
    default boolean isSecret(Node node) {
        return false;
    }

    /** Whether {@code node} is busy (waiting for an answer, moving): replay waits. Asked for a target and parents. */
    default boolean isBusy(Node node) {
        return false;
    }

    /**
     * Records what the person does on {@code node} and inside it, from now on, through {@code recording}, and returns
     * true; or returns false when not known. When true, the recorder records nothing of its own there. Asked once per
     * node, the first time the person's input reaches it.
     */
    default boolean record(Node node, Recording recording) {
        return false;
    }

    /**
     * Acts out {@code step} on {@code node} as the person would, and returns true; or returns false when not known, and
     * the standard way acts. The step's values are plain text: variables are already replaced. Throws
     * {@link IllegalArgumentException}, with the reason, when the step cannot be done on this node.
     */
    default boolean act(Step step, Node node) {
        return false;
    }

    /** What {@code node} shows, as {@code expect ... shows} compares it; null when not known. */
    default String shown(Node node) {
        return null;
    }

    /** What an adapter records through. */
    interface Recording {

        /** Whether the person caused a change on {@code node} just now: their input or the focus is in it. */
        boolean byPerson(Node node);

        /** The target {@code node} is named by in its window; null when it has none. */
        Target target(Node node);

        /** A value from {@code node} as a step writes it: a secret's or a hidden text's variable, or the text. */
        String value(Node node, Target target, String text, boolean freeText);

        /** Adds a step, after any text still being edited; a change again on the same target replaces it. */
        void record(Step step, Node source);

        /** Runs when the recording stops: to take off what the adapter put on. */
        void onStop(Runnable undo);
    }
}
