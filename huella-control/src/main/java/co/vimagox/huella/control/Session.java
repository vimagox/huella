package co.vimagox.huella.control;

import co.vimagox.huella.Player;
import co.vimagox.huella.diagnostics.Diagnostics;
import co.vimagox.huella.Recorder;
import co.vimagox.huella.Report;
import co.vimagox.huella.Script;
import co.vimagox.huella.Targets;
import co.vimagox.huella.format.ScriptFormat;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Huella inside a running app, answering requests: one JSON object in, one out. The requests are {@code windows},
 * {@code targets}, {@code play} (a script's text, {@code variables}, {@code robot}, {@code timeout}, {@code diagnostics}: true or
 * {@code "messages"}), {@code record}
 * ({@code hideText}), {@code stop} and {@code quit}; an answer with {@code error} says why one failed. The command
 * line's host serves it on standard input and output, {@link Control} on a local connection. Call it off the UI
 * thread.
 */
public final class Session {

    private final Supplier<Window> first;
    private Window main;
    private Recorder recorder;
    private volatile boolean quit;
    private volatile Diagnostics diagnostics;

    /** {@code first} gives the window to play in when there is none yet or the last one closed; on the UI thread. */
    public Session(Supplier<Window> first) {
        this.first = first;
    }

    /** The first showing stage without an owner and not Huella's own: the app's main window, or null. */
    public static Window firstStage() {
        for (Window w : windows(null)) {
            if (w instanceof Stage && ((Stage) w).getOwner() == null) {
                return w;
            }
        }
        return null;
    }

    /** The answer to one request line, as a JSON line. */
    public synchronized String answer(String line) {
        Map<String, Object> answer;
        try {
            Object parsed = Json.parse(line);
            if (!(parsed instanceof Map)) {
                throw new IllegalArgumentException("a request is a JSON object");
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> request = (Map<String, Object>) parsed;
            answer = handle(request);
        } catch (Throwable e) {
            answer = Json.object("error", message(e));
        }
        return Json.write(answer);
    }

    /** Whether a {@code quit} request came. */
    public boolean quitAsked() {
        return quit;
    }

    /** Whether a request line is {@code quit}. */
    public static boolean isQuit(String line) {
        try {
            Object parsed = Json.parse(line);
            return parsed instanceof Map && "quit".equals(((Map<?, ?>) parsed).get("op"));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** What to say when the app is ready: its windows. */
    public String ready() throws Exception {
        return Json.write(Json.object("ready", true, "windows", fx(this::titles)));
    }

    /**
     * Diagnostics kept on for the app's life (the agent's {@code diagnostics}): every play notes their findings.
     * Null: a play has them only when it asks.
     */
    public void diagnostics(Diagnostics always) {
        this.diagnostics = always;
    }

    /** The window scripts play in from now on. */
    public void main(Window window) {
        this.main = window;
    }

    private Map<String, Object> handle(Map<String, Object> request) throws Exception {
        Object op = request.get("op");
        if (op == null) {
            throw new IllegalArgumentException("a request needs an op");
        }
        switch (String.valueOf(op)) {
            case "quit":
                quit = true;
                return Json.object("bye", true);
            case "windows":
                return Json.object("windows", fx(this::titles));
            case "targets":
                return Json.object("windows", fx(this::targets));
            case "play":
                return play(request);
            case "record":
                return fx(() -> record(Boolean.TRUE.equals(request.get("hideText"))));
            case "stop":
                return fx(this::stopRecording);
            default:
                throw new IllegalArgumentException("no such op: " + op);
        }
    }

    // The window to play in: the main one while it shows, else the first.
    private Window main() {
        if (main == null || !main.isShowing()) {
            main = first.get();
        }
        return main;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> play(Map<String, Object> request) throws Exception {
        Object text = request.get("script");
        if (!(text instanceof String)) {
            throw new IllegalArgumentException("play needs a script");
        }
        Script script = ScriptFormat.read((String) text);
        Window window = fx(this::main);
        if (window == null) {
            throw new IllegalStateException("the app shows no window");
        }
        Player.Options options = Player.options();
        Object variables = request.get("variables");
        if (variables instanceof Map) {
            for (Map.Entry<String, Object> e : ((Map<String, Object>) variables).entrySet()) {
                options.variable(e.getKey(), String.valueOf(e.getValue()));
            }
        }
        if (Boolean.TRUE.equals(request.get("robot"))) {
            options.byRobot();
        }
        if (request.get("timeout") instanceof Number) {
            options.timeout(((Number) request.get("timeout")).longValue());
        }
        Object asked = request.get("diagnostics");
        Diagnostics own = null;
        Diagnostics always = diagnostics;
        if (always != null) {
            options.observer(always.observer());
        } else if (Boolean.TRUE.equals(asked) || "messages".equals(asked)) {
            own = Diagnostics.start(Diagnostics.options().messages("messages".equals(asked)));
            options.observer(own.observer());
        } else if (asked != null && !Boolean.FALSE.equals(asked)) {
            throw new IllegalArgumentException("diagnostics is true, false or \"messages\": " + asked);
        }
        Report report;
        try {
            report = Player.play(script, window, options);
        } finally {
            if (own != null) {
                own.close();
            }
        }
        Map<String, Object> answer = Json.object("passed", report.passed(), "text", report.toString(),
                "report", new Json.Raw(report.toJson()));
        if (!report.passed() && report.picture() != null) {
            Path file = Files.createTempFile("huella-", ".png");
            try {
                report.writePicture(file);
                answer.put("picture", Base64.getEncoder().encodeToString(Files.readAllBytes(file)));
            } finally {
                Files.deleteIfExists(file);
            }
        }
        return answer;
    }

    private Map<String, Object> record(boolean hideText) {
        if (recorder != null) {
            throw new IllegalStateException("already recording");
        }
        Window window = main();
        if (window == null) {
            throw new IllegalStateException("the app shows no window");
        }
        recorder = hideText ? Recorder.hidingText() : Recorder.create();
        recorder.attach(window);
        for (Window w : windows(window)) {
            if (w != window && w instanceof Stage) {
                recorder.attach(w);
            }
        }
        return Json.object("recording", true, "followsNewWindows", Recorder.followsNewWindows());
    }

    private Map<String, Object> stopRecording() {
        if (recorder == null) {
            throw new IllegalStateException("not recording");
        }
        Recorder r = recorder;
        recorder = null;
        r.stop();
        return Json.object("script", ScriptFormat.write(r.script()), "hidden", r.hiddenValues(),
                "warnings", r.warnings());
    }

    private List<Object> titles() {
        Window m = main();
        List<Object> titles = new ArrayList<>();
        for (Window w : windows(m)) {
            titles.add(Json.object("title", w instanceof Stage ? ((Stage) w).getTitle() : null, "main", w == m));
        }
        return titles;
    }

    private List<Object> targets() {
        Window m = main();
        List<Object> list = new ArrayList<>();
        for (Window w : windows(m)) {
            if (w.getScene() == null) {
                continue;
            }
            List<Object> targets = new ArrayList<>();
            for (Targets.Name n : Targets.all(w.getScene())) {
                targets.add(Json.object("name", ScriptFormat.write(n.target()), "role", n.role(), "shows", n.shown(),
                        "stability", n.stability().name().toLowerCase(java.util.Locale.ROOT), "why", n.why()));
            }
            list.add(Json.object("title", w instanceof Stage ? ((Stage) w).getTitle() : null, "main", w == m,
                    "targets", targets));
        }
        return list;
    }

    // The app's showing windows, main first, without popups or windows marked as tools'.
    private static List<Window> windows(Window main) {
        List<Window> list = new ArrayList<>();
        if (main != null && main.isShowing()) {
            list.add(main);
        }
        ObservableList<Window> all = allWindows();
        if (all == null) {
            return list;
        }
        for (Window w : new ArrayList<>(all)) {
            if (!list.contains(w) && w.isShowing() && !(w instanceof PopupWindow) && !ignored(w)) {
                list.add(w);
            }
        }
        return list;
    }

    private static boolean ignored(Window w) {
        Object mark = w.getScene() == null || w.getScene().getRoot() == null ? null
                : w.getScene().getRoot().getProperties().get(Recorder.IGNORED);
        return Boolean.TRUE.equals(mark) || "true".equals(mark);
    }

    /** Every window JavaFX shows: JavaFX 9 and later, found by reflection; null on 8. */
    @SuppressWarnings("unchecked")
    public static ObservableList<Window> allWindows() {
        try {
            return (ObservableList<Window>) Window.class.getMethod("getWindows").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Runs {@code task} on the UI thread and waits for it; IllegalStateException when JavaFX is not started. */
    public static <T> T fx(Callable<T> task) throws Exception {
        return fx(task, 30_000);
    }

    /** As {@link #fx(Callable)}, waiting at most {@code timeoutMillis}. */
    public static <T> T fx(Callable<T> task, long timeoutMillis) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return task.call();
        }
        FutureTask<T> f = new FutureTask<>(task);
        Platform.runLater(f);
        try {
            return f.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw e;
        }
    }

    /** What went wrong, from the cause a wrapper hides. */
    public static String message(Throwable e) {
        while ((e instanceof java.lang.reflect.InvocationTargetException || e instanceof ExecutionException)
                && e.getCause() != null) {
            e = e.getCause();
        }
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }
}
