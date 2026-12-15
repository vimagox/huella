package co.vimagox.huella.diagnostics;

/**
 * Whether a closed window left memory: never a certainty, only what forced collections showed. A window still
 * reachable may be held by the app, or by something that lets go later; a heap dump shows what holds it.
 */
public final class Release {

    /** The outcomes. */
    public enum Status {
        /** Collected: the window and its scene. */
        RELEASED,
        /** Still in memory after every collection tried. */
        STILL_REACHABLE,
        /** The window has not closed. */
        STILL_OPEN,
        /** No window with that title was followed. */
        NOT_FOLLOWED,
        /** This platform keeps every closed window itself: a window Huella showed and closed was not collected. */
        NOT_CHECKED
    }

    private final Status status;
    private final int collections;
    private final String text;

    Release(Status status, int collections, String text) {
        this.status = status;
        this.collections = collections;
        this.text = text;
    }

    public Status status() {
        return status;
    }

    public boolean released() {
        return status == Status.RELEASED;
    }

    /** How many collections were forced. */
    public int collections() {
        return collections;
    }

    /** What happened, in a sentence. */
    @Override
    public String toString() {
        return text;
    }
}
