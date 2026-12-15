package co.vimagox.huella.diagnostics;

import co.vimagox.huella.Observer;
import co.vimagox.huella.Recorder;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.concurrent.Worker;
import javafx.scene.Group;
import javafx.scene.Parent;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Notes what an app does that no one sees: exceptions that reach no one, the UI thread blocked, windows still in
 * memory after they close. Off until started; {@link #close()} puts back what it changed. With a replay, give
 * {@link #observer()} to the player and each finding goes on the step that caused it; without one, read
 * {@link #findings()} and ask {@link #released(String)} when you like.
 *
 * <pre>
 * Diagnostics d = Diagnostics.start();
 * d.watch(task);                                  // a task whose failure no handler sees
 * ... the person, or a test, uses the app ...
 * d.findings();                                   // exceptions and stalls so far
 * d.released("Settings").get();                   // after the window "Settings" closed
 * d.close();
 * </pre>
 *
 * What it cannot see: an exception the app catches itself, one an executor keeps in its {@code Future}, a task not
 * given to {@link #watch(Worker)}.
 */
public final class Diagnostics implements AutoCloseable {

    /** How diagnostics run. */
    public static final class Options {
        private long stallMillis = 500;
        private boolean messages;
        private int collections = 10;
        private long releaseMillis = 5000;
        private boolean exceptionsFail = true;
        private long maxStallMillis;

        private Options() {
        }

        boolean exceptionsFail() {
            return exceptionsFail;
        }

        long maxStallMillis() {
            return maxStallMillis;
        }

        /** How long the UI thread may be blocked before it is a stall. Default 500 ms. */
        public Options stallMillis(long millis) {
            if (millis < Watchdog.BEAT * 2) {
                throw new IllegalArgumentException("a stall is at least " + Watchdog.BEAT * 2 + " ms: " + millis);
            }
            this.stallMillis = millis;
            return this;
        }

        /**
         * Writes exceptions' messages, which may hold what a person typed; secrets are replaced by their names.
         * Default: hidden.
         */
        public Options messages(boolean show) {
            this.messages = show;
            return this;
        }

        /**
         * How long a leak check keeps trying, after its quick collections, before it says a thing is still
         * reachable. Default 5 s.
         */
        public Options releaseMillis(long millis) {
            this.releaseMillis = millis;
            return this;
        }

        /**
         * Whether an exception no one caught fails the step it happened in. Default yes: in a scripted run it is
         * nearly always a bug. Off, for exploring: findings are notes only.
         */
        public Options exceptionsFail(boolean fail) {
            this.exceptionsFail = fail;
            return this;
        }

        /** A stall longer than this fails its step. Default none: stalls are notes only. */
        public Options maxStallMillis(long millis) {
            this.maxStallMillis = millis;
            return this;
        }

        /** How many collections a leak check forces quickly, before it waits longer. Default 10. */
        public Options collections(int count) {
            if (count < 1) {
                throw new IllegalArgumentException("at least one collection: " + count);
            }
            this.collections = count;
            return this;
        }
    }

    static final int MAX_FINDINGS = 1000;
    static final long COLLECTION_PAUSE = 100;

    private final Options options;
    private final Thread ui;
    private final Watchdog watchdog;
    private final List<Finding> findings = new ArrayList<>();
    private int dropped;
    private volatile int step;
    private volatile Map<String, String> hidden = Collections.emptyMap();
    private final List<Followed> followed = new ArrayList<>();
    private final Map<String, WeakReference<Object>> things = new LinkedHashMap<>();
    private final ListChangeListener<Window> opened;
    private final Thread.UncaughtExceptionHandler uiBefore;
    private final Thread.UncaughtExceptionHandler uiHandler;
    private final Thread.UncaughtExceptionHandler defaultBefore;
    private final Thread.UncaughtExceptionHandler defaultHandler;
    private volatile boolean closed;
    private static volatile Boolean platformKeepsWindows;

    private Diagnostics(Options options, Thread ui) {
        this.options = options;
        this.ui = ui;
        // in front of the handlers the app had, each passing the exception on to the one before it
        uiBefore = ui.getUncaughtExceptionHandler();
        uiHandler = (t, e) -> {
            add(Finding.exception(step, "the UI thread", e));
            uiBefore.uncaughtException(t, e);
        };
        ui.setUncaughtExceptionHandler(uiHandler);
        defaultBefore = Thread.getDefaultUncaughtExceptionHandler();
        defaultHandler = (t, e) -> {
            if (t != ui) {
                add(Finding.exception(step, "thread \"" + t.getName() + "\"", e));
            }
            if (defaultBefore != null) {
                defaultBefore.uncaughtException(t, e);
            } else {
                // what Java does with no default handler
                System.err.print("Exception in thread \"" + t.getName() + "\" ");
                e.printStackTrace(System.err);
            }
        };
        Thread.setDefaultUncaughtExceptionHandler(defaultHandler);
        ObservableList<Window> all = allWindows();
        if (all != null) {
            for (Window w : all) {
                follow(w);
            }
            opened = c -> {
                while (c.next()) {
                    for (Window w : c.getAddedSubList()) {
                        follow(w);
                    }
                }
            };
            all.addListener(opened);
        } else {
            opened = null;
        }
        watchdog = new Watchdog(this, ui, options.stallMillis);
    }

    public static Options options() {
        return new Options();
    }

    /** Starts with the defaults. JavaFX must be running; from any thread. */
    public static Diagnostics start() {
        return start(options());
    }

    /** Starts. JavaFX must be running; from any thread. */
    public static Diagnostics start(Options options) {
        return onUi(() -> new Diagnostics(options, Thread.currentThread()));
    }

    /** An observer for a replay: {@code Player.options().observer(diagnostics.observer())}. */
    public Observer observer() {
        return new DiagnosticsObserver(this, false);
    }

    /** Notes the failure of a task or service, which no uncaught-exception handler sees. From any thread. */
    public Diagnostics watch(Worker<?> worker) {
        Platform.runLater(() -> worker.exceptionProperty().addListener((o, was, e) -> {
            if (e != null && !closed) {
                add(Finding.exception(step, "a background task", e));
            }
        }));
        return this;
    }

    /**
     * Follows a window, so {@link #released(String)} can tell whether it left memory once closed. On JavaFX 9 and
     * later every window is followed already; on 8, give the windows to check here. Held weakly.
     */
    public Diagnostics watch(Window window) {
        Platform.runLater(() -> follow(window));
        return this;
    }

    /**
     * Follows anything that should leave memory, a controller or a model, by a name of the caller's choosing, so
     * {@link #released(String)} can be asked of it. Held weakly.
     */
    public Diagnostics watch(Object thing, String name) {
        synchronized (things) {
            things.put(Objects.requireNonNull(name), new WeakReference<>(Objects.requireNonNull(thing)));
        }
        return this;
    }

    /** The exceptions and stalls so far, in order; the first {@value #MAX_FINDINGS} are kept. */
    public synchronized List<Finding> findings() {
        return Collections.unmodifiableList(new ArrayList<>(findings));
    }

    /** Each finding as a report writes it, messages as the options say. */
    public String text(Finding f) {
        return f.text(options.messages, hidden);
    }

    /** A finding as fields, for tools and agents: as a report's JSON gives it. */
    public Map<String, Object> fields(Finding f) {
        return f.fields(options.messages, hidden);
    }

    /**
     * Whether the window titled {@code title}, closed, or the thing {@linkplain #watch(Object, String) watched} by
     * that name, has left memory: the options' number of collections quickly, then more until the options' time is
     * up. By title, so nothing of the caller's
     * holds it. Not on the UI thread's account: it answers later, from a thread of its own.
     */
    public CompletableFuture<Release> released(String title) {
        CompletableFuture<Release> answer = new CompletableFuture<>();
        Thread t = new Thread(() -> {
            try {
                answer.complete(check(title));
            } catch (Exception e) {
                answer.completeExceptionally(e);
            }
        }, "huella-diagnostics-release");
        t.setDaemon(true);
        t.start();
        return answer;
    }

    /** Puts back the handlers it replaced, if no one replaced them since, and stops its thread. From any thread. */
    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        watchdog.stop();
        if (ui.getUncaughtExceptionHandler() == uiHandler) {
            ui.setUncaughtExceptionHandler(uiBefore == ui.getThreadGroup() ? null : uiBefore);
        }
        if (Thread.getDefaultUncaughtExceptionHandler() == defaultHandler) {
            Thread.setDefaultUncaughtExceptionHandler(defaultBefore);
        }
        if (opened != null) {
            Platform.runLater(() -> allWindows().removeListener(opened));
        }
    }

    // ---- for the observer

    Options settings() {
        return options;
    }

    int step() {
        return step;
    }

    void step(int index) {
        step = index;
    }

    void hide(Map<String, String> values) {
        Map<String, String> h = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (e.getKey().startsWith("secret") || e.getKey().startsWith("text")) {
                h.put(e.getKey(), e.getValue());
            }
        }
        hidden = h;
    }

    Watchdog watchdog() {
        return watchdog;
    }

    synchronized void add(Finding f) {
        if (closed) {
            return;
        }
        if (findings.size() < MAX_FINDINGS) {
            findings.add(f);
        } else {
            dropped++;
        }
    }

    synchronized List<Finding> since(int from) {
        return new ArrayList<>(findings.subList(Math.min(from, findings.size()), findings.size()));
    }

    synchronized int count() {
        return findings.size();
    }

    /** The nodes in the app's showing windows (not popups, not Huella's own). On the UI thread. */
    int nodes() {
        int n = 0;
        for (Window w : showing()) {
            if (w.getScene() != null && w.getScene().getRoot() != null) {
                n += count(w.getScene().getRoot());
            }
        }
        return n;
    }

    // ---- windows

    /** A window followed weakly: the window, its last scene, its last title. */
    static final class Followed {
        final WeakReference<Window> window;
        volatile WeakReference<Scene> scene;
        volatile String title;

        Followed(Window w) {
            window = new WeakReference<>(w);
            remember(w);
        }

        void remember(Window w) {
            scene = new WeakReference<>(w.getScene());
            title = w instanceof Stage ? ((Stage) w).getTitle() : null;
        }

        boolean gone() {
            return window.get() == null && scene.get() == null;
        }
    }

    // On the UI thread.
    void follow(Window w) {
        if (w == null || w instanceof PopupWindow) {
            return;
        }
        synchronized (followed) {
            for (Followed f : followed) {
                if (f.window.get() == w) {
                    return;
                }
            }
            if (followed.size() > 500) {
                followed.removeIf(Followed::gone);
            }
            Followed f = new Followed(w);
            followed.add(f);
            // the listener holds the handle, which holds the window weakly
            ChangeListener<Object> update = (o, was, is) -> {
                Window now = f.window.get();
                if (now != null && (now.isShowing() || now.getScene() != null)) {
                    f.remember(now);
                }
            };
            w.showingProperty().addListener(update);
            w.sceneProperty().addListener(update);
            if (w instanceof Stage) {
                ((Stage) w).titleProperty().addListener(update);
            }
        }
    }

    private List<Window> showing() {
        List<Window> list = new ArrayList<>();
        synchronized (followed) {
            for (Followed f : followed) {
                Window w = f.window.get();
                if (w != null && w.isShowing() && !ignored(w)) {
                    list.add(w);
                }
            }
        }
        return list;
    }

    private Release check(String title) throws Exception {
        WeakReference<Object> thing;
        synchronized (things) {
            thing = things.get(title);
        }
        if (thing != null) {
            return checkThing(title, thing);
        }
        List<Followed> named = new ArrayList<>();
        Boolean open = onUi(() -> {
            boolean showing = false;
            synchronized (followed) {
                for (Followed f : followed) {
                    Window w = f.window.get();
                    String t = w instanceof Stage ? ((Stage) w).getTitle() : null;
                    if (title.equals(f.title) || title.equals(t)) {
                        named.add(f);
                        showing |= w != null && w.isShowing();
                    }
                }
            }
            return showing;
        });
        String name = "window \"" + title + "\"";
        if (open) {
            return new Release(Release.Status.STILL_OPEN, title, true, 0, 0, name + " is still open");
        }
        if (named.isEmpty()) {
            return new Release(Release.Status.NOT_FOLLOWED, title, true, 0, 0, "no window titled \"" + title + "\" was seen"
                    + (allWindows() == null ? ": on JavaFX 8, give it to Diagnostics.watch(window)" : ""));
        }
        Collected c = collect(() -> {
            for (Followed f : named) {
                if (!f.gone()) {
                    return false;
                }
            }
            return true;
        });
        if (c.gone) {
            return release(Release.Status.RELEASED, title, true, c, name + " was released after " + c);
        }
        if (platformKeepsWindows()) {
            return release(Release.Status.NOT_CHECKED, title, true, c, "not checked: this platform keeps closed"
                    + " windows (a window Huella showed and closed was still reachable too), as headless Monocle"
                    + " before 21 does; check on the platform the app runs on");
        }
        return release(Release.Status.STILL_REACHABLE, title, true, c, stillReachable(name, title, c));
    }

    private String stillReachable(String name, String title, Collected c) {
        return name + " is still reachable after " + c + ". Something longer-lived points at it, most often a"
                + " listener or a binding on an app-wide property, or a handler on another window: take them off"
                + " when it closes. A heap dump shows what holds it: jcmd " + Pid.text() + " GC.heap_dump "
                + file(title) + ".hprof";
    }

    private Release checkThing(String name, WeakReference<Object> thing) throws Exception {
        Collected c = collect(() -> thing.get() == null);
        String quoted = "\"" + name + "\"";
        return c.gone ? release(Release.Status.RELEASED, name, false, c, quoted + " was released after " + c)
                : release(Release.Status.STILL_REACHABLE, name, false, c, stillReachable(quoted, name, c));
    }

    private static Release release(Release.Status status, String name, boolean window, Collected c, String text) {
        return new Release(status, name, window, c.count, c.millis, text);
    }

    /** What forcing collections came to: whether all went, how many collections, how long. */
    static final class Collected {
        final boolean gone;
        final int count;
        final long millis;

        Collected(boolean gone, int count, long millis) {
            this.gone = gone;
            this.count = count;
            this.millis = millis;
        }

        /** "1 collection", "6 collections", or with the time when it was long: "38 collections over 5.0 s". */
        @Override
        public String toString() {
            String n = count + (count == 1 ? " collection" : " collections");
            return millis < 1000 ? n : n + " over " + millis / 1000 + "." + millis % 1000 / 100 + " s";
        }
    }

    /**
     * Forces collections, each after a round trip to the UI thread, until {@code gone} says so: the options' number
     * quickly, {@value #COLLECTION_PAUSE} ms apart, then more slowly until the options' time is up. Only a thing that
     * stays pays for the wait.
     */
    private Collected collect(Callable<Boolean> gone) throws Exception {
        long started = System.nanoTime();
        for (int i = 1; ; i++) {
            onUi(() -> null);
            System.gc();
            Thread.sleep(i <= options.collections ? COLLECTION_PAUSE : COLLECTION_PAUSE * 2);
            long millis = (System.nanoTime() - started) / 1_000_000L;
            if (gone.call()) {
                return new Collected(true, i, millis);
            }
            if (i >= options.collections && millis >= options.releaseMillis) {
                return new Collected(false, i, millis);
            }
        }
    }

    /**
     * Whether this platform keeps closed windows itself, as headless Monocle before 21 does: told by showing and
     * closing a window of Huella's own, unseen, and seeing whether it goes. Asked once, only when a window stayed.
     */
    private boolean platformKeepsWindows() throws Exception {
        if (platformKeepsWindows == null) {
            WeakReference<Window> probe = onUi(() -> {
                Stage s = new Stage(StageStyle.UTILITY);
                Group root = new Group();
                root.getProperties().put(Recorder.IGNORED, true);
                s.setScene(new Scene(root, 1, 1));
                s.setOpacity(0);
                s.show();
                s.hide();
                return new WeakReference<>(s);
            });
            Followed f = onUi(() -> new Followed(probe.get()));
            platformKeepsWindows = !collect(f::gone).gone;
        }
        return platformKeepsWindows;
    }

    // ---- helpers

    private static String file(String title) {
        String f = title.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return f.isEmpty() ? "window" : f;
    }

    private static boolean ignored(Window w) {
        Object mark = w.getScene() == null || w.getScene().getRoot() == null ? null
                : w.getScene().getRoot().getProperties().get(Recorder.IGNORED);
        return Boolean.TRUE.equals(mark) || "true".equals(mark);
    }

    private static int count(Node node) {
        int n = 1;
        if (node instanceof Parent) {
            for (Node c : ((Parent) node).getChildrenUnmodifiable()) {
                n += count(c);
            }
        }
        return n;
    }

    /** Every window JavaFX shows: JavaFX 9 and later, by reflection; null on 8. */
    @SuppressWarnings("unchecked")
    static ObservableList<Window> allWindows() {
        try {
            return (ObservableList<Window>) Window.class.getMethod("getWindows").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Runs {@code work} on the UI thread and waits for it, or runs it here if this is the UI thread. */
    static <T> T onUi(Callable<T> work) {
        try {
            if (Platform.isFxApplicationThread()) {
                return work.call();
            }
            AtomicReference<T> out = new AtomicReference<>();
            AtomicReference<Exception> failed = new AtomicReference<>();
            CountDownLatch done = new CountDownLatch(1);
            Platform.runLater(() -> {
                try {
                    out.set(work.call());
                } catch (Exception e) {
                    failed.set(e);
                } finally {
                    done.countDown();
                }
            });
            if (!done.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("the UI thread did not answer in 30 s: is JavaFX running?");
            }
            if (failed.get() != null) {
                throw failed.get();
            }
            return out.get();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
