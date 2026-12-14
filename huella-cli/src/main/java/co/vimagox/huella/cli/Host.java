package co.vimagox.huella.cli;

import co.vimagox.huella.Player;
import co.vimagox.huella.Recorder;
import co.vimagox.huella.Report;
import co.vimagox.huella.Script;
import co.vimagox.huella.Targets;
import co.vimagox.huella.format.ScriptFormat;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.ObservableList;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.BufferedReader;
import java.io.FileDescriptor;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/**
 * Runs inside the app's own JVM: starts the app, waits for its first window, then answers one JSON request per line on
 * standard input with one JSON line on standard output, marked with {@link #MARK}. The app's own standard output goes
 * to standard error, so it never mixes with the answers. Nothing listens on the network.
 */
public final class Host {

    /** What starts each answer line; any other line on standard output is not Huella's. */
    static final String MARK = "huella> ";

    private static Stage primary;
    /** Why the app's launch ended with an error, so the wait for its window ends at once. */
    private static volatile Throwable launchFailed;

    private final PrintStream answers;
    private Window main;
    private Recorder recorder;

    private Host(PrintStream answers) {
        this.answers = answers;
    }

    /** {@code Host <start timeout ms> <app class> [app arguments...]}. */
    public static void main(String[] args) throws Exception {
        PrintStream answers = new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8");
        System.setOut(System.err);
        Host host = new Host(answers);
        long timeout = Long.parseLong(args[0]);
        String[] appArgs = new String[args.length - 2];
        System.arraycopy(args, 2, appArgs, 0, appArgs.length);
        try {
            start(args[1], appArgs);
            host.main = host.waitForWindow(timeout);
        } catch (Throwable e) {
            host.answer(Json.object("ready", false, "error", message(e)));
            // JavaFX's shutdown can wait on a toolkit that never started
            Runtime.getRuntime().halt(1);
        }
        host.answer(Json.object("ready", true, "windows", host.titles()));
        host.serve();
    }

    // ---------------------------------------------------------------- starting the app

    private static void start(String className, String[] args) throws Exception {
        Class<?> app = Class.forName(className, false, Host.class.getClassLoader());
        boolean listsWindows = allWindows() != null;
        if (Application.class.isAssignableFrom(app)) {
            @SuppressWarnings("unchecked")
            Class<? extends Application> type = (Class<? extends Application>) app;
            if (listsWindows) {
                daemon(() -> Application.launch(type, args), "app");
            } else {
                // JavaFX 8 lists no windows: start the app ourselves to know its first stage
                Launcher.type = type;
                daemon(() -> Application.launch(Launcher.class, args), "app");
            }
            return;
        }
        if (!listsWindows) {
            throw new IllegalArgumentException(className + " is not a javafx.application.Application: on JavaFX 8, "
                    + "Huella starts the app itself to find its window, so --app must name the Application class");
        }
        Method main = app.getMethod("main", String[].class);
        if (!Modifier.isStatic(main.getModifiers())) {
            throw new IllegalArgumentException(className + ".main is not static");
        }
        daemon(() -> {
            try {
                main.invoke(null, (Object) args);
            } catch (ReflectiveOperationException e) {
                System.err.println("huella: the app's main failed: " + message(e));
            }
        }, "app");
    }

    /** Starts the app on JavaFX 8 as its launcher would, keeping its first stage. */
    public static final class Launcher extends Application {
        static Class<? extends Application> type;
        private Application app;

        @Override
        public void start(Stage stage) throws Exception {
            primary = stage;
            app = type.getConstructor().newInstance();
            app.init();
            app.start(stage);
        }

        @Override
        public void stop() throws Exception {
            if (app != null) {
                app.stop();
            }
        }
    }

    private static void daemon(Runnable r, String name) {
        Thread t = new Thread(() -> {
            try {
                r.run();
            } catch (Throwable e) {
                launchFailed = e;
                throw e;
            }
        }, name);
        t.setDaemon(true);
        t.start();
    }

    private Window waitForWindow(long timeout) throws Exception {
        long end = System.currentTimeMillis() + timeout;
        while (System.currentTimeMillis() < end) {
            if (launchFailed != null) {
                throw new IllegalStateException("the app failed to start: " + message(launchFailed), launchFailed);
            }
            try {
                Window w = fx(this::firstWindow, Math.max(1, end - System.currentTimeMillis()));
                if (w != null) {
                    return w;
                }
            } catch (IllegalStateException | java.util.concurrent.TimeoutException notYet) {
                // the toolkit is not started yet, or busy starting the app
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("no window showed within " + timeout + " ms");
    }

    // The window to play in: the first stage of the app that shows and has no owner.
    private Window firstWindow() {
        if (primary != null) {
            return primary.isShowing() ? primary : null;
        }
        for (Window w : windows()) {
            if (w instanceof Stage && ((Stage) w).getOwner() == null) {
                return w;
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- requests

    private void serve() throws Exception {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (String line; (line = in.readLine()) != null; ) {
            if (line.trim().isEmpty()) {
                continue;
            }
            Map<String, Object> answer;
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> request = (Map<String, Object>) Json.parse(line);
                String op = (String) request.get("op");
                if ("quit".equals(op)) {
                    answer(Json.object("bye", true));
                    break;
                }
                answer = handle(op, request);
            } catch (Throwable e) {
                answer = Json.object("error", message(e));
            }
            answer(answer);
        }
        // standard input closed or quit: whoever started the app is gone or done with it
        try {
            Platform.exit();
        } finally {
            Runtime.getRuntime().halt(0);
        }
    }

    private Map<String, Object> handle(String op, Map<String, Object> request) throws Exception {
        if (op == null) {
            throw new IllegalArgumentException("a request needs an op");
        }
        switch (op) {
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

    @SuppressWarnings("unchecked")
    private Map<String, Object> play(Map<String, Object> request) throws Exception {
        Script script = ScriptFormat.read((String) request.get("script"));
        Window window = fx(() -> main.isShowing() ? main : firstWindow());
        if (window == null) {
            throw new IllegalStateException("the app shows no window");
        }
        main = window;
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
        Report report = Player.play(script, window, options);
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
        recorder = hideText ? Recorder.hidingText() : Recorder.create();
        recorder.attach(main);
        for (Window w : windows()) {
            if (w != main && w instanceof Stage) {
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
        List<Object> titles = new ArrayList<>();
        for (Window w : windows()) {
            titles.add(Json.object("title", w instanceof Stage ? ((Stage) w).getTitle() : null, "main", w == main));
        }
        return titles;
    }

    private List<Object> targets() {
        List<Object> list = new ArrayList<>();
        for (Window w : windows()) {
            if (w.getScene() == null) {
                continue;
            }
            List<Object> targets = new ArrayList<>();
            for (Targets.Name n : Targets.all(w.getScene())) {
                targets.add(Json.object("name", ScriptFormat.write(n.target()), "role", n.role(), "shows", n.shown(),
                        "stability", n.stability().name().toLowerCase(java.util.Locale.ROOT), "why", n.why()));
            }
            list.add(Json.object("title", w instanceof Stage ? ((Stage) w).getTitle() : null, "main", w == main,
                    "targets", targets));
        }
        return list;
    }

    // The app's showing windows, main first, without popups or windows marked as tools'.
    private List<Window> windows() {
        List<Window> list = new ArrayList<>();
        if (main != null && main.isShowing()) {
            list.add(main);
        }
        ObservableList<Window> all = allWindows();
        if (all == null) {
            if (primary != null && primary.isShowing() && !list.contains(primary)) {
                list.add(primary);
            }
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
    private static ObservableList<Window> allWindows() {
        try {
            return (ObservableList<Window>) Window.class.getMethod("getWindows").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- plumbing

    private void answer(Map<String, Object> answer) {
        synchronized (answers) {
            answers.println(MARK + Json.write(answer));
            answers.flush();
        }
    }

    /** Runs {@code task} on the UI thread and waits for it; IllegalStateException when JavaFX is not started. */
    private static <T> T fx(Callable<T> task) throws Exception {
        return fx(task, 30_000);
    }

    private static <T> T fx(Callable<T> task, long timeoutMillis) throws Exception {
        if (Platform.isFxApplicationThread()) {
            return task.call();
        }
        FutureTask<T> f = new FutureTask<>(task);
        Platform.runLater(f);
        try {
            return f.get(timeoutMillis, TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) {
                throw (Exception) cause;
            }
            throw e;
        }
    }

    static String message(Throwable e) {
        while ((e instanceof java.lang.reflect.InvocationTargetException
                || e instanceof java.util.concurrent.ExecutionException) && e.getCause() != null) {
            e = e.getCause();
        }
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }
}
