package co.vimagox.huella.attach;

import co.vimagox.huella.control.Control;
import co.vimagox.huella.control.Session;
import co.vimagox.huella.Recorder;
import co.vimagox.huella.diagnostics.Diagnostics;
import co.vimagox.huella.ui.RecordingBar;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.io.IOException;
import java.io.PrintStream;
import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Huella in an app that does not include it, with no change to its code: {@code java
 * -javaagent:huella-attach.jar[=OPTIONS] ...}. It puts the recording bar's shortcut on each of the app's windows,
 * and with {@code control} lets {@code huella --attach} run scripts in the running app. Options, joined by commas:
 * <ul>
 *   <li>{@code shortcut=Shortcut+Shift+R}: the keys that show and close the bar (this by default);</li>
 *   <li>{@code bar=off}: no shortcut, no bar;</li>
 *   <li>{@code control}: a connection on this machine only, found through a file for this user alone;</li>
 *   <li>{@code folder=PATH}: where that file goes ({@code ~/.huella/attach} by default);</li>
 *   <li>{@code diagnostics}: notes for the app's whole life what no one sees (exceptions no one caught, the UI
 *   thread blocked), on the steps of each run through the control and in the bar's bug report;
 *   {@code diagnostics=messages} shows exceptions' messages too, which may hold typed text.</li>
 * </ul>
 * JavaFX 9 or later: JavaFX 8 has no list of its windows to find them by.
 */
public final class Agent {

    /** The default keys that show and close the bar. */
    public static final String SHORTCUT = "Shortcut+Shift+R";

    private final KeyCombination shortcut;
    private final boolean control;
    private final Path folder;
    private final PrintStream log;
    private final Map<Window, Runnable> installed = new IdentityHashMap<>();
    private volatile boolean stopped;
    private ObservableList<Window> windows;
    private ListChangeListener<Window> listener;
    private Control server;
    private final String diagnosticsOption;
    private Diagnostics diagnostics;
    private Runnable unobserve;

    private Agent(String options, PrintStream log) {
        this.log = log;
        String keys = SHORTCUT;
        boolean bar = true;
        boolean ctl = false;
        Path dir = null;
        String diag = null;
        for (String option : options == null ? new String[0] : options.split(",")) {
            String o = option.trim();
            if (o.isEmpty()) {
                continue;
            }
            int eq = o.indexOf('=');
            String name = eq < 0 ? o : o.substring(0, eq).trim();
            String value = eq < 0 ? null : o.substring(eq + 1).trim();
            switch (name) {
                case "shortcut":
                    keys = value;
                    break;
                case "bar":
                    bar = !"off".equals(value) && !"false".equals(value);
                    break;
                case "control":
                    ctl = value == null || "on".equals(value) || "true".equals(value);
                    break;
                case "folder":
                    dir = Paths.get(value);
                    break;
                case "diagnostics":
                    if (value != null && !"messages".equals(value) && !"on".equals(value) && !"off".equals(value)) {
                        throw new IllegalArgumentException("diagnostics takes nothing, on, off or messages: " + value);
                    }
                    diag = "off".equals(value) ? null : value == null ? "on" : value;
                    break;
                default:
                    throw new IllegalArgumentException("no option " + name
                            + "; the options are shortcut=KEYS, bar=off, control, folder=PATH,"
                            + " diagnostics[=messages]");
            }
        }
        this.shortcut = bar ? KeyCombination.valueOf(keys) : null;
        this.control = ctl;
        this.folder = dir;
        this.diagnosticsOption = diag;
    }

    /** Called by the JVM before the app's {@code main}, for {@code -javaagent}. */
    public static void premain(String options, Instrumentation instrumentation) {
        start(options, System.err);
    }

    /** Called by the JVM when the agent is loaded into an app already running. */
    public static void agentmain(String options, Instrumentation instrumentation) {
        start(options, System.err);
    }

    /**
     * Starts the agent: waits on a thread of its own for JavaFX to start, then for each window. Returns null, having
     * said why on {@code log}, when it cannot work here.
     */
    public static Agent start(String options, PrintStream log) {
        Agent agent;
        try {
            agent = new Agent(options, log);
        } catch (IllegalArgumentException e) {
            log.println("huella-attach: " + e.getMessage());
            return null;
        }
        if (Session.allWindows() == null) {
            log.println("huella-attach: this JavaFX lists no windows (JavaFX 8): Huella needs JavaFX 9 or later here");
            return null;
        }
        Thread t = new Thread(agent::waitForJavaFX, "huella-attach");
        t.setDaemon(true);
        t.start();
        return agent;
    }

    // Platform.runLater refuses until the app has started JavaFX.
    private void waitForJavaFX() {
        while (!stopped) {
            try {
                Platform.runLater(this::install);
                return;
            } catch (IllegalStateException notYet) {
                try {
                    Thread.sleep(100);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private void install() {
        if (stopped) {
            return;
        }
        if (diagnosticsOption != null) {
            diagnostics = Diagnostics.start(Diagnostics.options().messages("messages".equals(diagnosticsOption)));
            unobserve = RecordingBar.observe(diagnostics.observer());
            log.println("huella-attach: diagnostics on");
        }
        if (shortcut != null) {
            windows = Session.allWindows();
            listener = c -> {
                while (c.next()) {
                    for (Window w : c.getAddedSubList()) {
                        watch(w);
                    }
                }
            };
            windows.addListener(listener);
            for (Window w : new ArrayList<>(windows)) {
                watch(w);
            }
            log.println("huella-attach: " + shortcut.getDisplayText() + " shows the recording bar");
        }
        if (control) {
            Thread t = new Thread(() -> {
                try {
                    server = Control.start(null, folder, log).diagnostics(diagnostics);
                } catch (IOException e) {
                    log.println("huella-attach: no control: " + e.getMessage());
                }
            }, "huella-attach control");
            t.setDaemon(true);
            t.start();
        }
    }

    // A stage of the app's own gets the shortcut, once; owned windows and Huella's are left alone.
    private void watch(Window w) {
        if (stopped || installed.containsKey(w) || !(w instanceof Stage) || ((Stage) w).getOwner() != null) {
            return;
        }
        if (w.getScene() != null && w.getScene().getRoot() != null
                && Boolean.TRUE.equals(w.getScene().getRoot().getProperties().get(Recorder.IGNORED))) {
            return;
        }
        installed.put(w, RecordingBar.installShortcut(w, shortcut));
    }

    /** The control's connection, once open; null without {@code control}. */
    public Control control() {
        return server;
    }

    /** Takes the shortcuts away and closes the control. On the UI thread, or before JavaFX starts. */
    public void stop() {
        stopped = true;
        if (windows != null) {
            windows.removeListener(listener);
        }
        List<Runnable> undo = new ArrayList<>(installed.values());
        installed.clear();
        for (Runnable r : undo) {
            r.run();
        }
        if (server != null) {
            server.close();
        }
        if (unobserve != null) {
            unobserve.run();
        }
        if (diagnostics != null) {
            diagnostics.close();
        }
    }
}
