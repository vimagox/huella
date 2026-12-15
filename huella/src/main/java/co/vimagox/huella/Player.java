package co.vimagox.huella;

import co.vimagox.huella.format.Templates;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.event.ActionEvent;
import javafx.event.Event;
import javafx.geometry.Bounds;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ChoiceBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.MultipleSelectionModel;
import javafx.scene.control.RadioButton;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.control.Toggle;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Popup;
import javafx.stage.Window;
import javafx.stage.WindowEvent;
import javafx.util.Duration;
import javafx.util.StringConverter;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.LinkedHashSet;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ExecutionException;

/**
 * Plays a script back in a window, step by step on the UI thread: each step finds its target, waits until it is
 * visible, enabled and not busy (polling, never sleeping), acts as the control itself would (fire, set the text and
 * commit, select), and checks expectations. The first step that fails stops the replay; the {@link Report} says which
 * and why, with a picture of the window.
 */
public final class Player {

    /** The pseudo-class an app (or a component library) sets on a node while it waits for work. */
    public static final PseudoClass PENDING = PseudoClass.getPseudoClass("pending");

    private static final long POLL_MILLIS = 25;
    /** How long the app gets to take a robot's input before the next step. */
    private static final long ROBOT_SETTLE_MILLIS = 60;

    private Player() {
    }

    /** How a replay runs. */
    public static final class Options {
        private long timeout = 5000;
        private long paced;
        private boolean robot;
        private final Map<String, String> variables = new LinkedHashMap<>();
        private final List<Window> windows = new ArrayList<>();
        private final List<Observer> observers = new ArrayList<>();

        private Options() {
        }

        /** How long a step waits for its target, in milliseconds; a step's own {@code within} wins. Default 5 s. */
        public Options timeout(long millis) {
            this.timeout = millis;
            return this;
        }

        /** Shows each target for this long, highlighted, before acting on it: for a demo or a bug report. */
        public Options paced(long millis) {
            this.paced = millis;
            return this;
        }

        /**
         * Acts with the real pointer and keys where it can ({@code press}, {@code toggle}, {@code set} on a text,
         * {@code key}), for bugs in input handling that acting by meaning skips; a step's {@code by meaning} wins.
         * JavaFX 11 and later; on 8 every step acts by meaning. A step's own {@code by robot} asks for it alone.
         */
        public Options byRobot() {
            this.robot = true;
            return this;
        }

        /** A variable's value, over the script's default. Secrets ({@code secret1}...) are given here. */
        public Options variable(String name, String value) {
            variables.put(name, Objects.requireNonNull(value));
            return this;
        }

        public Options variables(Map<String, String> values) {
            variables.putAll(values);
            return this;
        }

        /** One more window to look in: needed on JavaFX 8 for a window the app opens, as 8 does not list them. */
        public Options window(Window window) {
            windows.add(Objects.requireNonNull(window));
            return this;
        }

        /** Sees each step and may note what it caused: {@code Diagnostics.start().observer()}, for one. */
        public Options observer(Observer observer) {
            observers.add(Objects.requireNonNull(observer));
            return this;
        }

        Options copy() {
            Options o = new Options();
            o.observers.addAll(observers);
            o.timeout = timeout;
            o.paced = paced;
            o.robot = robot;
            o.variables.putAll(variables);
            o.windows.addAll(windows);
            return o;
        }
    }

    /** Whether steps can act by robot here: JavaFX 11 and later. */
    public static boolean robotAvailable() {
        return Robots.available();
    }

    /** What a node shows, as {@code expect ... shows} reads it. On the UI thread. */
    static String shown(Node node) {
        return Run.shown(node);
    }

    public static Options options() {
        return new Options();
    }

    /** Plays {@code script} in {@code window} and waits for the report. Not on the UI thread: it would block it. */
    public static Report play(Script script, Window window) {
        return play(script, window, options());
    }

    public static Report play(Script script, Window window, Options options) {
        if (Platform.isFxApplicationThread()) {
            throw new IllegalStateException("play waits for the UI thread; on it, use start");
        }
        try {
            return start(script, window, options).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException(e.getCause());
        }
    }

    /**
     * Plays {@code script} once per row of {@code table}, the row's values over the options' and the script's. Before
     * each row, {@code start} runs on the UI thread and gives the window to play in: a fresh one, or the same one put
     * back as it was (it may close the one before). A variable that neither the table, the options nor the script
     * gives is an error before anything runs. Not on the UI thread.
     */
    public static TableReport playEach(Script script, Table table, Callable<Window> start, Options options) {
        Set<String> missing = new LinkedHashSet<>(script.variablesUsed());
        missing.removeAll(script.variables().keySet());
        missing.removeAll(options.variables.keySet());
        missing.removeAll(table.columns());
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("the script uses " + missing
                    + ", which neither the table, the options nor the script gives");
        }
        List<TableReport.Row> rows = new ArrayList<>();
        int index = 0;
        for (Map<String, String> row : table.rows()) {
            index++;
            Window window;
            try {
                FutureTask<Window> task = new FutureTask<>(start);
                if (Platform.isFxApplicationThread()) {
                    throw new IllegalStateException("playEach waits for the UI thread; call it from another");
                }
                Platform.runLater(task);
                window = task.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", e);
            } catch (ExecutionException e) {
                throw new IllegalStateException("starting row " + index + " failed: " + e.getCause(), e.getCause());
            }
            rows.add(new TableReport.Row(index, row, play(script, window, options.copy().variables(row))));
        }
        return new TableReport(rows);
    }

    /** Starts playing {@code script} in {@code window}, from any thread; the future completes with the report. */
    public static CompletableFuture<Report> start(Script script, Window window, Options options) {
        Run run = new Run(script, window, options);
        if (Platform.isFxApplicationThread()) {
            run.next();
        } else {
            Platform.runLater(run::next);
        }
        return run.future;
    }

    /** What a step's attempt came to. */
    private static final class Outcome {
        static final Outcome DONE = new Outcome(false, null);
        /** The step has acted and finishes itself, once the app has taken the input. */
        static final Outcome SETTLING = new Outcome(false, null);
        /** The step has put off its next attempt itself. */
        static final Outcome LATER = new Outcome(false, null);
        final boolean fail;
        final String reason;

        private Outcome(boolean fail, String reason) {
            this.fail = fail;
            this.reason = reason;
        }

        static Outcome waitFor(String reason) {
            return new Outcome(false, reason);
        }

        static Outcome fail(String reason) {
            return new Outcome(true, reason);
        }

        boolean done() {
            return this == DONE;
        }
    }

    /** What a target came to in the windows: a node, a menu item or a window, or why none. */
    private static final class Located {
        Node node;
        MenuItem item;
        Window window;
        String whyNot;
    }

    /** One replay, driven on the UI thread. */
    private static final class Run {
        final Script script;
        final Window main;
        final Options options;
        final Map<String, String> values = new LinkedHashMap<>();
        final CompletableFuture<Report> future = new CompletableFuture<>();
        final List<Report.Result> results = new ArrayList<>();
        int index;
        long started;
        long deadline;
        boolean acted;
        boolean shown;
        Popup highlight;
        // weak: a window the app closed must be free to go, as "is released" checks
        WeakReference<Window> lastWindow = new WeakReference<>(null);
        Robots robots;
        final List<Observer> observers = new ArrayList<>();
        final List<Note> notes = new ArrayList<>();
        boolean ending;
        CompletableFuture<Observer.Answer> answer;

        Run(Script script, Window main, Options options) {
            this.script = script;
            this.main = main;
            this.options = options;
            values.putAll(script.variables());
            values.putAll(options.variables);
            observers.addAll(options.observers);
            observers.addAll(found(script, observers));
        }

        // Observers on the class path, made only for a state this script expects that none given answers.
        static List<Observer> found(Script script, List<Observer> given) {
            Set<String> wanted = new LinkedHashSet<>();
            for (Step s : script.steps()) {
                if (s.kind() == Step.Kind.EXPECT && Step.OBSERVED_STATES.contains(s.word())) {
                    wanted.add(s.word());
                }
            }
            for (Observer o : given) {
                wanted.removeAll(o.states());
            }
            List<Observer> found = new ArrayList<>();
            if (wanted.isEmpty()) {
                return found;
            }
            ClassLoader loader = Thread.currentThread().getContextClassLoader();
            for (Observer o : ServiceLoader.load(Observer.class, loader != null ? loader
                    : Observer.class.getClassLoader())) {
                if (!Collections.disjoint(o.states(), wanted)) {
                    found.add(o);
                    wanted.removeAll(o.states());
                }
            }
            return found;
        }

        boolean begun;

        void next() {
            if (!begun) {
                begun = true;
                for (Observer o : observers) {
                    try {
                        o.started(script, main, Collections.unmodifiableMap(values));
                    } catch (RuntimeException e) {
                        notes.add(Note.of("an observer failed: " + e));
                    }
                }
            }
            while (index < script.steps().size() && script.steps().get(index).kind() == Step.Kind.COMMENT) {
                index++;
            }
            if (index >= script.steps().size()) {
                done(new Report(results, null, null));
                return;
            }
            Step step = script.steps().get(index);
            started = System.nanoTime();
            long within = options.timeout;
            String option = step.options().get("within");
            if (option != null) {
                try {
                    within = millis(Templates.resolve(option, values));
                } catch (IllegalArgumentException e) {
                    fail(e.getMessage());
                    return;
                }
            }
            deadline = started + within * 1_000_000L;
            acted = false;
            shown = false;
            answer = null;
            notes.clear();
            for (Observer o : observers) {
                try {
                    o.before(index + 1, step);
                } catch (RuntimeException e) {
                    notes.add(Note.of("an observer failed: " + e));
                }
            }
            attempt();
        }

        /** Whether the topmost frame outside the JDK and JavaFX is the app's, not Huella's. */
        static boolean thrownByTheApp(Throwable e) {
            for (StackTraceElement f : e.getStackTrace()) {
                String c = f.getClassName();
                if (c.startsWith("java.") || c.startsWith("javax.") || c.startsWith("jdk.") || c.startsWith("sun.")
                        || c.startsWith("com.sun.") || c.startsWith("javafx.")) {
                    continue;
                }
                return !huellas(c);
            }
            return false;
        }

        /** The app's topmost frame, written as Java 8 writes it: no class loader or module before the class. */
        static String appsFrame(Throwable e) {
            for (StackTraceElement f : e.getStackTrace()) {
                String c = f.getClassName();
                if (!(c.startsWith("java.") || c.startsWith("javax.") || c.startsWith("jdk.") || c.startsWith("sun.")
                        || c.startsWith("com.sun.") || c.startsWith("javafx.") || huellas(c))) {
                    return c + "." + f.getMethodName() + "(" + (f.getFileName() == null ? "Unknown Source"
                            : f.getLineNumber() >= 0 ? f.getFileName() + ":" + f.getLineNumber() : f.getFileName())
                            + ")";
                }
            }
            return "an unknown frame";
        }

        // Huella's own packages; another under co.vimagox.huella (a demo, a test) is an app.
        static boolean huellas(String className) {
            String prefix = "co.vimagox.huella.";
            if (!className.startsWith(prefix)) {
                return false;
            }
            String rest = className.substring(prefix.length());
            int dot = rest.indexOf('.');
            return dot < 0 || Arrays.asList("format", "ui", "control", "cli", "attach", "diagnostics", "ladrillo")
                    .contains(rest.substring(0, dot));
        }

        void attempt() {
            Step step = script.steps().get(index);
            Outcome o;
            try {
                o = attempt(resolve(step));
            } catch (RuntimeException e) {
                if (thrownByTheApp(e)) {
                    // as with a person's click, the UI thread's uncaught-exception handler is told, so the app and
                    // diagnostics see it; the step fails, its message hidden as typed text is
                    Thread ui = Thread.currentThread();
                    ui.getUncaughtExceptionHandler().uncaughtException(ui, e);
                    o = Outcome.fail("the app's handler threw " + e.getClass().getName() + " (message hidden), at "
                            + appsFrame(e));
                } else if (e instanceof IllegalArgumentException || e instanceof IllegalStateException
                        || e instanceof UnsupportedOperationException) {
                    o = Outcome.fail(e.getMessage());
                } else {
                    o = Outcome.fail("Huella failed: " + e);
                }
            }
            if (o.done()) {
                passed();
            } else if (o == Outcome.SETTLING) {
                later(ROBOT_SETTLE_MILLIS, this::passed);
            } else if (o == Outcome.LATER) {
                return;
            } else if (o.fail || System.nanoTime() > deadline) {
                fail(o.reason);
            } else {
                later(POLL_MILLIS, this::attempt);
            }
        }

        void passed() {
            finish(Report.Status.PASSED);
        }

        void finish(Report.Status status) {
            end(status, null);
        }

        void fail(String reason) {
            end(Report.Status.FAILED, reason);
        }

        // A step's outcome is written one turn of the UI thread later, so what it posted with runLater has run and
        // observers see it as this step's.
        void end(Report.Status status, String reason) {
            if (ending) {
                return;
            }
            ending = true;
            hideHighlight();
            long millis = elapsed();
            Platform.runLater(() -> ended(status, reason, millis));
        }

        void ended(Report.Status outcome, String why, long millis) {
            ending = false;
            Report.Status status = outcome;
            String reason = why;
            Step step = script.steps().get(index);
            List<Note> all = after(step, status != Report.Status.FAILED);
            if (status != Report.Status.FAILED) {
                for (Note n : all) {
                    if (n.fails()) {
                        status = Report.Status.FAILED;
                        reason = n.text();
                        break;
                    }
                }
            }
            results.add(new Report.Result(index + 1, step, status, millis, all));
            if (status != Report.Status.FAILED) {
                index++;
                next();
                return;
            }
            for (int i = index + 1; i < script.steps().size(); i++) {
                Step rest = script.steps().get(i);
                if (rest.kind() != Step.Kind.COMMENT) {
                    results.add(new Report.Result(i + 1, rest, Report.Status.NOT_RUN, 0));
                }
            }
            Image picture = null;
            Window last = lastWindow.get();
            Window w = last != null && last.isShowing() ? last : main;
            if (w.getScene() != null && w.isShowing()) {
                try {
                    picture = w.getScene().snapshot(null);
                } catch (RuntimeException e) {
                    picture = null;
                }
            }
            done(new Report(results, reason, picture));
        }

        List<Note> after(Step step, boolean passed) {
            List<Note> all = new ArrayList<>(notes);
            for (Observer o : observers) {
                try {
                    all.addAll(o.after(index + 1, step, passed));
                } catch (RuntimeException e) {
                    all.add(Note.of("an observer failed: " + e));
                }
            }
            return all;
        }

        // An expect state the core does not check: the first observer that answers it, now or later.
        Outcome observed(Resolved s) {
            if (answer == null) {
                for (Observer o : observers) {
                    if (o.states().contains(s.word)) {
                        answer = o.expect(s.target, s.word);
                        if (answer != null) {
                            break;
                        }
                    }
                }
                if (answer == null) {
                    return Outcome.fail("nothing here checks \"is " + s.word + "\": huella-diagnostics does, on the"
                            + " class path or given as an observer");
                }
                int at = index;
                answer.whenComplete((a, e) -> Platform.runLater(() -> answered(at, a, e)));
            }
            return Outcome.LATER;
        }

        void answered(int at, Observer.Answer a, Throwable e) {
            if (at != index || future.isDone()) {
                return;
            }
            if (e != null || a == null) {
                fail("the check failed: " + (e != null ? e : "no answer"));
            } else if (a.kind() == Observer.Answer.Kind.FAILS) {
                if (!a.note().fields().isEmpty()) {
                    notes.add(a.note());
                }
                fail(a.text());
            } else {
                if (a.note() != null) {
                    notes.add(a.note());
                }
                finish(a.kind() == Observer.Answer.Kind.HOLDS ? Report.Status.PASSED : Report.Status.NOT_CHECKED);
            }
        }

        void done(Report report) {
            for (Observer o : observers) {
                try {
                    o.finished(report);
                } catch (RuntimeException e) {
                    // the report is already written; an observer's failure here changes nothing
                }
            }
            future.complete(report);
        }

        long elapsed() {
            return (System.nanoTime() - started) / 1_000_000L;
        }

        void later(long millis, Runnable r) {
            PauseTransition pause = new PauseTransition(Duration.millis(millis));
            pause.setOnFinished(e -> r.run());
            pause.play();
        }

        // ------------------------------------------------------------ variables

        Resolved resolve(Step s) {
            List<String> vs = new ArrayList<>();
            for (String v : s.values()) {
                vs.add(text(v));
            }
            Target t = s.target() == null ? null : resolve(s.target());
            return Resolved.of(s, t, vs);
        }

        Target resolve(Target t) {
            Target r;
            if (!t.ids().isEmpty()) {
                r = Target.id(t.ids().toArray(new String[0]));
            } else if (t.index() > 0) {
                r = Target.index(t.role(), t.index());
            } else if (t.role() != null) {
                r = Target.role(t.role(), text(t.text()));
            } else {
                r = Target.text(text(t.text()));
            }
            return t.within() == null ? r : r.in(text(t.within()));
        }

        String text(String template) {
            for (String name : Templates.names(template)) {
                if (!values.containsKey(name)) {
                    throw new IllegalArgumentException("no value for the variable " + name
                            + (name.startsWith("secret") ? ": a secret is never recorded, give it to the player"
                            : ": give it to the player or declare it in the script"));
                }
            }
            return Templates.resolve(template, values);
        }

        // ------------------------------------------------------------ one attempt at a step

        Outcome attempt(Resolved s) {
            if (s.kind == Step.Kind.EXPECT && Step.OBSERVED_STATES.contains(s.word)) {
                return observed(s);
            }
            switch (s.kind) {
                case OPEN: {
                    if (!isWindow(s.target)) {
                        break;
                    }
                    Window w = window(s.target);
                    return w != null ? Outcome.DONE : Outcome.waitFor("no window titled \"" + s.target.text()
                            + "\" is open");
                }
                case CLOSE: {
                    if (!isWindow(s.target)) {
                        break;
                    }
                    Window w = window(s.target);
                    if (w == null) {
                        return Outcome.DONE;
                    }
                    if (!acted) {
                        acted = true;
                        WindowEvent request = new WindowEvent(w, WindowEvent.WINDOW_CLOSE_REQUEST);
                        Event.fireEvent(w, request);
                        if (!request.isConsumed()) {
                            w.hide();
                        }
                    }
                    return w.isShowing() ? Outcome.waitFor("the window \"" + s.target.text() + "\" stays open")
                            : Outcome.DONE;
                }
                case KEY:
                    if (s.target == null) {
                        Scene scene = focusedScene();
                        Node owner = scene.getFocusOwner();
                        if (byRobot(s) && robotKey(s.value)) {
                            return Outcome.SETTLING;
                        }
                        key(owner != null ? owner : scene.getRoot(), s.value);
                        return Outcome.DONE;
                    }
                    break;
                default:
                    break;
            }
            Located at = locate(s.target);
            if (s.kind == Step.Kind.WAIT) {
                return state(at, s.word, s.target);
            }
            if (s.kind == Step.Kind.EXPECT) {
                return "shows".equals(s.word) ? shows(at, s.value, s.target) : state(at, s.word, s.target);
            }
            if (at.whyNot != null) {
                return Outcome.waitFor(at.whyNot);
            }
            String notReady = at.item != null ? notReady(at.item) : notReady(at.node);
            if (notReady != null) {
                return Outcome.waitFor(s.target + " is " + notReady);
            }
            if (options.paced > 0 && !shown) {
                shown = true;
                highlight(at.node);
                deadline += options.paced * 1_000_000L;
                later(options.paced, this::attempt);
                return Outcome.LATER;
            }
            if (at.item != null) {
                if (s.kind != Step.Kind.PRESS) {
                    return Outcome.fail("a menu item can only be pressed: " + s.target);
                }
                at.item.fire();
                return Outcome.DONE;
            }
            if (byRobot(s) && robotAct(s, at.node)) {
                return Outcome.SETTLING;
            }
            act(s, at.node);
            return Outcome.DONE;
        }

        // ------------------------------------------------------------ acting by robot

        boolean byRobot(Resolved s) {
            String by = s.options.get("by");
            boolean wanted = by == null ? options.robot : "robot".equals(by);
            if (!wanted) {
                return false;
            }
            if (robots == null) {
                robots = Robots.create();
            }
            return robots != null;
        }

        // The real pointer and keys, for the steps they can do; false: act by meaning.
        boolean robotAct(Resolved s, Node node) {
            switch (s.kind) {
                case PRESS:
                    if (!(node instanceof ButtonBase)) {
                        return false;
                    }
                    robots.click(node);
                    return true;
                case TOGGLE: {
                    Boolean now = checked(node);
                    if (now == null || node instanceof RadioButton && !"on".equals(s.word)) {
                        return false;
                    }
                    if (now != "on".equals(s.word)) {
                        robots.click(node);
                    }
                    return true;
                }
                case SET: {
                    if (!(node instanceof TextInputControl) || !visible(node)) {
                        return false;
                    }
                    List<KeyCode[]> keys;
                    try {
                        keys = typing(s.value);
                    } catch (IllegalArgumentException e) {
                        if (s.options.get("by") == null) {
                            return false;     // a robot for the whole script: this text by meaning
                        }
                        throw e;
                    }
                    robots.click(node);
                    // the text there is replaced: selected as the field itself does, as a select-all key may type
                    ((TextInputControl) node).selectAll();
                    if (keys.isEmpty()) {
                        robots.type(KeyCode.BACK_SPACE);
                    }
                    for (KeyCode[] k : keys) {
                        if (k.length == 2) {
                            robots.press(k[0]);
                            robots.type(k[1]);
                            robots.release(k[0]);
                        } else {
                            robots.type(k[0]);
                        }
                    }
                    if ("enter".equals(s.options.get("commit"))) {
                        robots.type(KeyCode.ENTER);
                    }
                    return true;
                }
                case KEY:
                    if (node.isFocusTraversable()) {
                        node.requestFocus();
                    }
                    return robotKey(s.value);
                default:
                    return false;
            }
        }

        // The keys that type a text: letters, digits, space and . , - only, which every keyboard has in one place.
        static List<KeyCode[]> typing(String text) {
            List<KeyCode[]> keys = new ArrayList<>();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                KeyCode code;
                boolean shift = false;
                if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9') {
                    code = KeyCode.getKeyCode(String.valueOf(Character.toUpperCase(c)));
                } else if (c >= 'A' && c <= 'Z') {
                    code = KeyCode.getKeyCode(String.valueOf(c));
                    shift = true;
                } else if (c == ' ') {
                    code = KeyCode.SPACE;
                } else if (c == '.') {
                    code = KeyCode.PERIOD;
                } else if (c == ',') {
                    code = KeyCode.COMMA;
                } else if (c == '-') {
                    code = KeyCode.MINUS;
                } else {
                    code = null;
                }
                if (code == null) {
                    throw new IllegalArgumentException("by robot types letters, digits, space and . , - only, not \""
                            + c + "\"; write by meaning on this step");
                }
                keys.add(shift ? new KeyCode[]{KeyCode.SHIFT, code} : new KeyCode[]{code});
            }
            return keys;
        }

        // A shortcut with the real keys: its modifiers held while the key is typed.
        boolean robotKey(String keys) {
            KeyCombination k;
            try {
                k = KeyCombination.valueOf(keys);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("not a key: \"" + keys + "\"");
            }
            if (!(k instanceof KeyCodeCombination)) {
                throw new IllegalArgumentException("not a key: \"" + keys + "\"");
            }
            // which key Shortcut is, as JavaFX itself matches it
            boolean mac = new KeyCodeCombination(KeyCode.A, KeyCombination.SHORTCUT_DOWN).match(
                    new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.A, false, false, false, true));
            boolean shortcut = k.getShortcut() == KeyCombination.ModifierValue.DOWN;
            List<KeyCode> held = new ArrayList<>();
            if (k.getControl() == KeyCombination.ModifierValue.DOWN || shortcut && !mac) {
                held.add(KeyCode.CONTROL);
            }
            if (k.getMeta() == KeyCombination.ModifierValue.DOWN || shortcut && mac) {
                held.add(KeyCode.META);
            }
            if (k.getAlt() == KeyCombination.ModifierValue.DOWN) {
                held.add(KeyCode.ALT);
            }
            if (k.getShift() == KeyCombination.ModifierValue.DOWN) {
                held.add(KeyCode.SHIFT);
            }
            for (KeyCode m : held) {
                robots.press(m);
            }
            robots.type(((KeyCodeCombination) k).getCode());
            for (int i = held.size() - 1; i >= 0; i--) {
                robots.release(held.get(i));
            }
            return true;
        }

        // ------------------------------------------------------------ finding

        Located locate(Target t) {
            Located at = new Located();
            List<Window> windows = Windows.showing(main, options.windows);
            if ("menu".equals(t.role()) && t.text() != null) {
                MenuItem item = menuItem(windows, t.text());
                if (item != null) {
                    at.item = item;
                    return at;
                }
            }
            // in the window the title names if it names another one; else the main window first, then the others
            List<Window> where = new ArrayList<>();
            for (Window w : windows) {
                if (w != main && t.within() != null && t.within().equals(Windows.title(w))
                        && !t.within().equals(Windows.title(main))) {
                    where.add(w);
                }
            }
            if (where.isEmpty()) {
                where = windows;
            }
            List<Node> matches = new ArrayList<>();
            String why = null;
            for (Window w : where) {
                if (w.getScene() == null) {
                    continue;
                }
                if (!matches.isEmpty()) {
                    break;
                }
                Targets.Found found = Targets.find(w.getScene(), t);
                matches.addAll(found.matches());
                if (why == null) {
                    why = found.reason();
                }
            }
            if (matches.size() == 1) {
                at.node = matches.get(0);
                lastWindow = new WeakReference<>(at.node.getScene().getWindow());
            } else if (matches.isEmpty()) {
                at.whyNot = why != null ? why : "nothing is named " + t;
            } else {
                at.whyNot = matches.size() + " nodes are named " + t + "; a title (in \"...\") or an id tells them apart";
            }
            return at;
        }

        // A window is named by its title: dialog "Delete", window "Settings", or the title alone.
        static boolean isWindow(Target t) {
            return t.ids().isEmpty() && t.index() == 0
                    && (t.role() == null || "window".equals(t.role()) || "dialog".equals(t.role()));
        }

        Window window(Target t) {
            for (Window w : Windows.showing(main, options.windows)) {
                if (w.isShowing() && t.text() != null && t.text().equals(Windows.title(w))) {
                    lastWindow = new WeakReference<>(w);
                    return w;
                }
            }
            return null;
        }

        Scene focusedScene() {
            for (Window w : Windows.showing(main, options.windows)) {
                if (w.isFocused() && w.getScene() != null) {
                    return w.getScene();
                }
            }
            return main.getScene();
        }

        MenuItem menuItem(List<Window> windows, String path) {
            List<String> parts = Arrays.asList(path.split(java.util.regex.Pattern.quote(Step.PATH_SEPARATOR), -1));
            for (Window w : windows) {
                if (w.getScene() != null && w.getScene().getRoot() != null) {
                    MenuItem item = menuItem(w.getScene().getRoot(), parts);
                    if (item != null) {
                        return item;
                    }
                }
            }
            return null;
        }

        MenuItem menuItem(Node node, List<String> parts) {
            if (node instanceof MenuBar) {
                MenuItem item = inItems(new ArrayList<MenuItem>(((MenuBar) node).getMenus()), parts);
                if (item != null) {
                    return item;
                }
            } else if (node instanceof MenuButton && parts.size() > 1
                    && parts.get(0).equals(plain(((MenuButton) node).getText(), true))) {
                MenuItem item = inItems(((MenuButton) node).getItems(), parts.subList(1, parts.size()));
                if (item != null) {
                    return item;
                }
            }
            for (Node child : SceneIndex.children(node)) {
                MenuItem item = menuItem(child, parts);
                if (item != null) {
                    return item;
                }
            }
            return null;
        }

        MenuItem inItems(List<MenuItem> items, List<String> parts) {
            for (MenuItem item : items) {
                if (parts.get(0).equals(plain(item.getText(), item.isMnemonicParsing()))) {
                    if (parts.size() == 1) {
                        return item instanceof Menu ? null : item;
                    }
                    if (item instanceof Menu) {
                        MenuItem found = inItems(((Menu) item).getItems(), parts.subList(1, parts.size()));
                        if (found != null) {
                            return found;
                        }
                    }
                }
            }
            return null;
        }

        static String plain(String text, boolean mnemonic) {
            if (text == null) {
                return "";
            }
            return mnemonic ? text.replaceAll("_(.)", "$1") : text;
        }

        // ------------------------------------------------------------ readiness and states

        String notReady(Node node) {
            if (!visible(node)) {
                return "not visible";
            }
            if (node.isDisabled()) {
                return "not enabled";
            }
            if (pending(node)) {
                return "pending";
            }
            Scene scene = node.getScene();
            if (scene.getCursor() == Cursor.WAIT || scene.getRoot() != null && scene.getRoot().getCursor() == Cursor.WAIT) {
                return "behind a busy window";
            }
            return null;
        }

        String notReady(MenuItem item) {
            for (MenuItem m = item; m != null; m = m.getParentMenu()) {
                if (!m.isVisible()) {
                    return "not visible";
                }
                if (m.isDisable()) {
                    return "not enabled";
                }
            }
            return null;
        }

        static boolean visible(Node node) {
            if (node.getScene() == null || node.getScene().getWindow() == null
                    || !node.getScene().getWindow().isShowing()) {
                return false;
            }
            for (Node n = node; n != null; n = n.getParent()) {
                if (!n.isVisible()) {
                    return false;
                }
            }
            return true;
        }

        static boolean pending(Node node) {
            for (Node n = node; n != null; n = n.getParent()) {
                if (n.getPseudoClassStates().contains(PENDING) || Adapters.isBusy(n)) {
                    return true;
                }
            }
            return false;
        }

        Outcome state(Located at, String state, Target t) {
            boolean found = at.node != null || at.item != null;
            boolean holds;
            switch (state) {
                case "hidden":
                    holds = !found || at.node != null && !visible(at.node) || at.item != null && !at.item.isVisible();
                    break;
                case "visible":
                    holds = found && (at.node != null ? visible(at.node) : at.item.isVisible());
                    break;
                case "enabled":
                    holds = found && (at.node != null ? !at.node.isDisabled() : !at.item.isDisable());
                    break;
                case "disabled":
                    holds = found && (at.node != null ? at.node.isDisabled() : at.item.isDisable());
                    break;
                case "focused":
                    holds = at.node != null && at.node.isFocused();
                    break;
                case "ready":
                    holds = found && (at.node != null ? notReady(at.node) == null : notReady(at.item) == null);
                    break;
                case "checked":
                case "unchecked": {
                    Boolean on = checked(at.node);
                    if (at.node != null && on == null) {
                        return Outcome.fail(t + " cannot be checked or unchecked");
                    }
                    holds = on != null && on == state.equals("checked");
                    break;
                }
                case "empty": {
                    String shown = at.node == null ? null : shown(at.node);
                    holds = at.node != null && (shown == null || shown.isEmpty());
                    break;
                }
                default:
                    return Outcome.fail("an unknown state: " + state);
            }
            if (holds) {
                return Outcome.DONE;
            }
            if (!found && !state.equals("hidden")) {
                return Outcome.waitFor(at.whyNot);
            }
            return Outcome.waitFor(t + " is not " + state);
        }

        Outcome shows(Located at, String expected, Target t) {
            if (at.node == null) {
                return Outcome.waitFor(at.whyNot != null ? at.whyNot : t + " is a menu item, which shows no text");
            }
            String shown = shown(at.node);
            if (expected.equals(shown)) {
                return Outcome.DONE;
            }
            return Outcome.waitFor("expected " + t + " to show \"" + expected + "\", it shows "
                    + (shown == null ? "nothing" : "\"" + shown + "\""));
        }

        static Boolean checked(Node node) {
            if (node instanceof CheckBox) {
                return ((CheckBox) node).isSelected();
            }
            if (node instanceof Toggle) {
                return ((Toggle) node).isSelected();
            }
            return null;
        }

        // What a node shows: its text, its value, its selection.
        @SuppressWarnings("unchecked")
        static String shown(Node node) {
            String adapted = Adapters.shown(node);
            if (adapted != null) {
                return adapted;
            }
            if (node instanceof TextInputControl) {
                return ((TextInputControl) node).getText();
            }
            if (node instanceof Labeled) {
                return ((Labeled) node).getText();
            }
            if (node instanceof ComboBox) {
                ComboBox<Object> c = (ComboBox<Object>) node;
                return c.getValue() == null ? null : convert(c.getConverter(), c.getValue());
            }
            if (node instanceof ChoiceBox) {
                ChoiceBox<Object> c = (ChoiceBox<Object>) node;
                return c.getValue() == null ? null : convert(c.getConverter(), c.getValue());
            }
            if (node instanceof Spinner) {
                Spinner<Object> s = (Spinner<Object>) node;
                return s.getValue() == null ? null : s.getValueFactory() == null ? String.valueOf(s.getValue())
                        : convert(s.getValueFactory().getConverter(), s.getValue());
            }
            if (node instanceof Slider) {
                return number(((Slider) node).getValue());
            }
            if (node instanceof ListView) {
                Object item = ((ListView<?>) node).getSelectionModel().getSelectedItem();
                return item == null ? null : String.valueOf(item);
            }
            if (node instanceof TreeView) {
                TreeItem<?> item = ((TreeView<?>) node).getSelectionModel().getSelectedItem();
                return item == null ? null : String.valueOf(item.getValue());
            }
            if (node instanceof TabPane) {
                Tab tab = ((TabPane) node).getSelectionModel().getSelectedItem();
                return tab == null ? null : tab.getText();
            }
            return null;
        }

        static String convert(StringConverter<Object> converter, Object value) {
            return converter != null ? converter.toString(value) : String.valueOf(value);
        }

        static String number(double v) {
            return java.math.BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros()
                    .toPlainString();
        }

        // ------------------------------------------------------------ acting by meaning

        @SuppressWarnings({"unchecked", "rawtypes"})
        void act(Resolved s, Node node) {
            if (node.isFocusTraversable()) {
                node.requestFocus();
            }
            if (Adapters.act(s.step(), node)) {
                return;
            }
            switch (s.kind) {
                case PRESS:
                    if (!(node instanceof ButtonBase)) {
                        throw new IllegalArgumentException(s.target + " cannot be pressed: it is a "
                                + SceneIndex.role(node));
                    }
                    ((ButtonBase) node).fire();
                    return;
                case TOGGLE: {
                    boolean on = "on".equals(s.word);
                    Boolean now = checked(node);
                    if (now == null) {
                        throw new IllegalArgumentException(s.target + " cannot be toggled: it is a "
                                + SceneIndex.role(node));
                    }
                    if (now != on) {
                        if (node instanceof RadioButton && !on) {
                            throw new IllegalArgumentException(s.target + " is a radio button: choose another");
                        }
                        ((ButtonBase) node).fire();
                    }
                    return;
                }
                case SET:
                    set(s, node);
                    return;
                case CHOOSE:
                    if ("path".equals(s.word)) {
                        choosePath(s, node);
                    } else {
                        choose(s, node);
                    }
                    return;
                case SLIDE: {
                    if (!(node instanceof Slider)) {
                        throw new IllegalArgumentException(s.target + " is not a slider");
                    }
                    Slider slider = (Slider) node;
                    double v;
                    try {
                        v = Double.parseDouble(s.value);
                    } catch (NumberFormatException e) {
                        throw new IllegalArgumentException("not a number to slide to: \"" + s.value + "\"");
                    }
                    slider.setValueChanging(true);
                    slider.setValue(v);
                    slider.setValueChanging(false);
                    return;
                }
                case SELECT:
                    select(s, node);
                    return;
                case KEY:
                    key(node, s.value);
                    return;
                case OPEN:
                case CLOSE:
                    throw new IllegalArgumentException(s.target + " cannot be " + (s.kind == Step.Kind.OPEN
                            ? "opened" : "closed") + ": it is a " + SceneIndex.role(node));
                default:
                    throw new IllegalArgumentException("a " + s.kind.keyword() + " step does not act");
            }
        }

        @SuppressWarnings("unchecked")
        void set(Resolved s, Node node) {
            String v = s.value;
            if (node instanceof TextInputControl) {
                TextInputControl text = (TextInputControl) node;
                text.setText(v);
                text.positionCaret(v.length());
                // committed by the next step's focus, or here when the person pressed Enter
                if ("enter".equals(s.options.get("commit")) && node instanceof TextField) {
                    Event.fireEvent(node, new ActionEvent(node, node));
                }
            } else if (node instanceof Spinner) {
                Spinner<Object> spinner = (Spinner<Object>) node;
                if (spinner.getValueFactory() == null) {
                    throw new IllegalArgumentException(s.target + " has no values");
                }
                spinner.getValueFactory().setValue(spinner.getValueFactory().getConverter().fromString(v));
            } else if (node instanceof DatePicker) {
                DatePicker picker = (DatePicker) node;
                picker.setValue(v.isEmpty() ? null : picker.getConverter().fromString(v));
            } else if (node instanceof ColorPicker) {
                ((ColorPicker) node).setValue(v.isEmpty() ? null : Color.web(v));
            } else {
                throw new IllegalArgumentException(s.target + " takes no text: it is a " + SceneIndex.role(node));
            }
        }

        @SuppressWarnings("unchecked")
        void choose(Resolved s, Node node) {
            String v = s.value;
            if (node instanceof ComboBox) {
                ComboBox<Object> combo = (ComboBox<Object>) node;
                for (Object item : combo.getItems()) {
                    if (v.equals(convert(combo.getConverter(), item))) {
                        combo.setValue(item);
                        return;
                    }
                }
                if (combo.isEditable() && combo.getConverter() != null) {
                    combo.setValue(combo.getConverter().fromString(v));
                    return;
                }
                throw noItem(s, combo.getItems(), combo.getConverter());
            }
            if (node instanceof ChoiceBox) {
                ChoiceBox<Object> choice = (ChoiceBox<Object>) node;
                for (Object item : choice.getItems()) {
                    if (v.equals(convert(choice.getConverter(), item))) {
                        choice.setValue(item);
                        return;
                    }
                }
                throw noItem(s, choice.getItems(), choice.getConverter());
            }
            if (node instanceof TabPane) {
                TabPane tabs = (TabPane) node;
                List<String> names = new ArrayList<>();
                for (Tab tab : tabs.getTabs()) {
                    if (v.equals(tab.getText())) {
                        tabs.getSelectionModel().select(tab);
                        return;
                    }
                    names.add(tab.getText());
                }
                throw new IllegalArgumentException("no tab \"" + v + "\" in " + s.target + "; tabs: " + names);
            }
            if (node instanceof ListView) {
                ListView<Object> list = (ListView<Object>) node;
                int i = indexOf(list.getItems(), v);
                if (i < 0) {
                    throw noItem(s, list.getItems(), null);
                }
                list.getSelectionModel().clearAndSelect(i);
                list.scrollTo(i);
                return;
            }
            throw new IllegalArgumentException(s.target + " has nothing to choose: it is a " + SceneIndex.role(node));
        }

        static int indexOf(List<?> items, String text) {
            for (int i = 0; i < items.size(); i++) {
                if (text.equals(String.valueOf(items.get(i)))) {
                    return i;
                }
            }
            return -1;
        }

        IllegalArgumentException noItem(Resolved s, List<?> items, StringConverter<Object> converter) {
            List<String> names = new ArrayList<>();
            for (Object item : items) {
                names.add(convert(converter, item));
                if (names.size() == 10) {
                    names.add("...");
                    break;
                }
            }
            return new IllegalArgumentException("no item \"" + s.value + "\" in " + s.target + "; items: " + names);
        }

        @SuppressWarnings("unchecked")
        void choosePath(Resolved s, Node node) {
            if (!(node instanceof TreeView)) {
                throw new IllegalArgumentException(s.target + " has no paths: it is a " + SceneIndex.role(node));
            }
            TreeView<Object> tree = (TreeView<Object>) node;
            List<String> parts = Arrays.asList(s.value.split(java.util.regex.Pattern.quote(Step.PATH_SEPARATOR), -1));
            TreeItem<Object> root = tree.getRoot();
            if (root == null) {
                throw new IllegalArgumentException(s.target + " is empty");
            }
            List<TreeItem<Object>> level = tree.isShowRoot() ? Collections.singletonList(root) : root.getChildren();
            TreeItem<Object> item = null;
            for (String part : parts) {
                item = null;
                List<String> names = new ArrayList<>();
                for (TreeItem<Object> i : level) {
                    if (part.equals(String.valueOf(i.getValue()))) {
                        item = i;
                        break;
                    }
                    names.add(String.valueOf(i.getValue()));
                }
                if (item == null) {
                    throw new IllegalArgumentException("no \"" + part + "\" on the path \"" + s.value + "\" in "
                            + s.target + "; there: " + names);
                }
                level = item.getChildren();
            }
            for (TreeItem<Object> p = item.getParent(); p != null; p = p.getParent()) {
                p.setExpanded(true);
            }
            tree.getSelectionModel().select(item);
            int row = tree.getRow(item);
            if (row >= 0) {
                tree.scrollTo(row);
            }
        }

        @SuppressWarnings("unchecked")
        void select(Resolved s, Node node) {
            List<?> items;
            MultipleSelectionModel<?> model;
            TableColumn<Object, ?> key = null;
            if (node instanceof TableView) {
                TableView<Object> table = (TableView<Object>) node;
                items = table.getItems();
                model = table.getSelectionModel();
                if (!table.getVisibleLeafColumns().isEmpty()) {
                    key = (TableColumn<Object, ?>) table.getVisibleLeafColumns().get(0);
                }
            } else if (node instanceof ListView) {
                items = ((ListView<?>) node).getItems();
                model = ((ListView<?>) node).getSelectionModel();
            } else {
                throw new IllegalArgumentException(s.target + " has no rows: it is a " + SceneIndex.role(node));
            }
            List<Integer> rows = new ArrayList<>();
            for (String wanted : s.values) {
                int found = -1;
                for (int i = 0; i < items.size(); i++) {
                    Object cell = key == null ? items.get(i) : key.getCellData(items.get(i));
                    if (wanted.equals(String.valueOf(cell))) {
                        found = i;
                        break;
                    }
                }
                if (found < 0) {
                    throw new IllegalArgumentException("no row \"" + wanted + "\" in " + s.target);
                }
                rows.add(found);
            }
            if (rows.size() > 1 && model.getSelectionMode() == SelectionMode.SINGLE) {
                throw new IllegalArgumentException(s.target + " selects one row only");
            }
            model.clearSelection();
            for (int r : rows) {
                model.select(r);
            }
        }

        // A key pressed and released on a node: through the scene, so accelerators and mnemonics see it.
        void key(Node node, String keys) {
            KeyCombination k;
            try {
                k = KeyCombination.valueOf(keys);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException("not a key: \"" + keys + "\"");
            }
            if (!(k instanceof KeyCodeCombination)) {
                throw new IllegalArgumentException("not a key: \"" + keys + "\"");
            }
            KeyCode code = ((KeyCodeCombination) k).getCode();
            boolean mac = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("mac");
            boolean shortcut = k.getShortcut() == KeyCombination.ModifierValue.DOWN;
            boolean shift = k.getShift() == KeyCombination.ModifierValue.DOWN;
            boolean control = k.getControl() == KeyCombination.ModifierValue.DOWN || shortcut && !mac;
            boolean alt = k.getAlt() == KeyCombination.ModifierValue.DOWN;
            boolean meta = k.getMeta() == KeyCombination.ModifierValue.DOWN || shortcut && mac;
            if (node.isFocusTraversable()) {
                node.requestFocus();
            }
            Event.fireEvent(node, new KeyEvent(KeyEvent.KEY_PRESSED, "", "", code, shift, control, alt, meta));
            Event.fireEvent(node, new KeyEvent(KeyEvent.KEY_RELEASED, "", "", code, shift, control, alt, meta));
        }

        // ------------------------------------------------------------ paced

        void highlight(Node node) {
            hideHighlight();
            if (node == null || node.getScene() == null) {
                return;
            }
            Bounds b = node.localToScreen(node.getBoundsInLocal());
            if (b == null) {
                return;
            }
            Rectangle frame = new Rectangle(b.getWidth() + 6, b.getHeight() + 6, Color.TRANSPARENT);
            frame.setStroke(Color.web("#e8590c"));
            frame.setStrokeWidth(3);
            frame.setArcWidth(8);
            frame.setArcHeight(8);
            frame.setMouseTransparent(true);
            highlight = new Popup();
            highlight.getContent().add(frame);
            highlight.show(node.getScene().getWindow(), b.getMinX() - 3, b.getMinY() - 3);
        }

        void hideHighlight() {
            if (highlight != null) {
                highlight.hide();
                highlight = null;
            }
        }
    }

    /** A step with its variables resolved: what is acted on. */
    private static final class Resolved {
        final Step.Kind kind;
        final Target target;
        final String word;
        final List<String> values;
        final String value;
        final Map<String, String> options;
        private final Step source;

        private Resolved(Step s, Target target, List<String> values) {
            this.source = s;
            this.kind = s.kind();
            this.target = target;
            this.word = s.word();
            this.values = values;
            this.value = values.isEmpty() ? null : values.get(0);
            this.options = s.options();
        }

        /** The step as an adapter acts it out: its values plain text. */
        Step step() {
            return Step.resolved(source, target, values);
        }

        static Resolved of(Step s, Target target, List<String> values) {
            return new Resolved(s, target, values);
        }
    }

    // "500ms", "5s", "2m", or a number of seconds.
    static long millis(String duration) {
        String d = duration.trim();
        try {
            if (d.endsWith("ms")) {
                return Long.parseLong(d.substring(0, d.length() - 2));
            }
            if (d.endsWith("s")) {
                return Math.round(Double.parseDouble(d.substring(0, d.length() - 1)) * 1000);
            }
            if (d.endsWith("m")) {
                return Math.round(Double.parseDouble(d.substring(0, d.length() - 1)) * 60_000);
            }
            return Math.round(Double.parseDouble(d) * 1000);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("not a duration: \"" + duration + "\" (as 500ms, 5s, 2m)");
        }
    }
}
