package co.vimagox.huella.diagnostics;

import co.vimagox.huella.Note;
import co.vimagox.huella.Observer;
import co.vimagox.huella.Report;
import co.vimagox.huella.Script;
import co.vimagox.huella.Step;
import co.vimagox.huella.Target;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Diagnostics in a replay: each step's exceptions and stalls in its notes, a large growth of the windows' nodes, and
 * the answer to {@code expect window "X" is released}. Made by {@link Diagnostics#observer()}, or by the player itself
 * for a script that expects a window released, with the default options; that one stops when the replay ends.
 */
public final class DiagnosticsObserver implements Observer {

    /** A step that adds this many nodes to the open windows or more is noted. */
    static final int NODES_NOTED = 1000;

    private final Diagnostics diagnostics;
    private final boolean own;
    private int reported;
    private int nodes = -1;

    /** For the player, which finds this class on the class path: diagnostics of its own, with the defaults. */
    public DiagnosticsObserver() {
        this(Diagnostics.start(), true);
    }

    DiagnosticsObserver(Diagnostics diagnostics, boolean own) {
        this.diagnostics = diagnostics;
        this.own = own;
        this.reported = diagnostics.count();
    }

    @Override
    public void started(Script script, Window window, Map<String, String> values) {
        diagnostics.hide(values);
        diagnostics.follow(window);
        nodes = diagnostics.nodes();
    }

    @Override
    public void before(int index, Step step) {
        diagnostics.step(index);
    }

    @Override
    public List<Note> after(int index, Step step, boolean passed) {
        diagnostics.watchdog().stepEnds();
        Diagnostics.Options o = diagnostics.settings();
        List<Note> notes = new ArrayList<>();
        for (Finding f : diagnostics.since(reported)) {
            String text = diagnostics.text(f);
            if (f.step() != 0 && f.step() != index) {
                text += " (in step " + f.step() + ")";
            }
            boolean fails = f.kind() == Finding.Kind.EXCEPTION ? o.exceptionsFail()
                    : o.maxStallMillis() > 0 && f.millis() > o.maxStallMillis();
            notes.add(fails ? Note.failing(text, diagnostics.fields(f)) : Note.of(text, diagnostics.fields(f)));
        }
        reported = diagnostics.count();
        int now = diagnostics.nodes();
        if (nodes >= 0 && now - nodes >= NODES_NOTED) {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("kind", "nodes");
            fields.put("added", now - nodes);
            fields.put("total", now);
            notes.add(Note.of("the open windows grew by " + (now - nodes) + " nodes, to " + now, fields));
        }
        nodes = now;
        return notes;
    }

    @Override
    public void finished(Report report) {
        diagnostics.step(0);
        diagnostics.hide(Collections.<String, String>emptyMap());
        if (own) {
            diagnostics.close();
        }
    }

    @Override
    public Set<String> states() {
        return Collections.singleton("released");
    }

    @Override
    public CompletableFuture<Answer> expect(Target target, String state) {
        if (!"released".equals(state)) {
            return null;
        }
        boolean window = target.ids().isEmpty() && target.index() == 0 && target.text() != null
                && (target.role() == null || "window".equals(target.role()) || "dialog".equals(target.role()));
        if (!window) {
            return CompletableFuture.completedFuture(Answer.fails("\"is released\" is for a window or a dialog,"
                    + " named by its title: " + target));
        }
        return diagnostics.released(target.text()).thenApply(r -> {
            Note note = Note.of(r.toString(), r.fields());
            switch (r.status()) {
                case RELEASED:
                    return Answer.holds(note);
                case NOT_CHECKED:
                    return Answer.notChecked(note);
                default:
                    return Answer.fails(note);
            }
        });
    }
}
