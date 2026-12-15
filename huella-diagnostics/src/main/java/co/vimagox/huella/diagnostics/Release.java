package co.vimagox.huella.diagnostics;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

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
    private final String name;
    private final boolean window;
    private final int collections;
    private final long millis;
    private final String text;

    Release(Status status, String name, boolean window, int collections, long millis, String text) {
        this.status = status;
        this.name = name;
        this.window = window;
        this.collections = collections;
        this.millis = millis;
        this.text = text;
    }

    /** The window's title, or the name a thing was watched by. */
    public String name() {
        return name;
    }

    /** How long the collections took. */
    public long millis() {
        return millis;
    }

    /** As fields, for tools and agents: kind "leak", name, status, collections, millis. */
    public Map<String, Object> fields() {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("kind", "leak");
        f.put(window ? "window" : "name", name);
        f.put("status", status.name().toLowerCase(Locale.ROOT));
        f.put("collections", collections);
        f.put("millis", millis);
        return f;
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
