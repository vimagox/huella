package co.vimagox.huella.cli;

import co.vimagox.huella.control.Json;
import co.vimagox.huella.control.Session;

import javafx.application.Application;
import javafx.application.Platform;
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
import java.util.concurrent.TimeoutException;

/**
 * Runs inside the app's own JVM: starts the app, waits for its first window, then serves a {@link Session} on standard
 * input and output, one JSON line each way. Each answer line starts with {@link #MARK}. The app's own standard output
 * goes to standard error, so it never mixes with the answers. Nothing listens on the network.
 */
public final class Host {

    /** What starts each answer line; any other line on standard output is not Huella's. */
    static final String MARK = "huella> ";

    /** The first stage on JavaFX 8, where Huella launches the app itself to know it. */
    private static volatile Stage primary;
    /** Why the app's launch ended with an error, so the wait for its window ends at once. */
    private static volatile Throwable launchFailed;

    private Host() {
    }

    /** {@code Host <start timeout ms> <app class> [app arguments...]}. */
    public static void main(String[] args) throws Exception {
        PrintStream answers = new PrintStream(new FileOutputStream(FileDescriptor.out), true, "UTF-8");
        System.setOut(System.err);
        long timeout = Long.parseLong(args[0]);
        String[] appArgs = new String[args.length - 2];
        System.arraycopy(args, 2, appArgs, 0, appArgs.length);
        Session session = new Session(Host::firstWindow);
        try {
            start(args[1], appArgs);
            session.main(waitForWindow(timeout));
            answers.println(MARK + session.ready());
        } catch (Throwable e) {
            answers.println(MARK + Json.write(Json.object("ready", false, "error", Session.message(e))));
            // JavaFX's shutdown can wait on a toolkit that never started
            Runtime.getRuntime().halt(1);
        }
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        for (String line; (line = in.readLine()) != null; ) {
            if (!line.trim().isEmpty()) {
                answers.println(MARK + session.answer(line));
                if (session.quitAsked()) {
                    break;
                }
            }
        }
        // standard input closed or quit: whoever started the app is gone or done with it
        try {
            Platform.exit();
        } finally {
            Runtime.getRuntime().halt(0);
        }
    }

    // ---------------------------------------------------------------- starting the app

    private static void start(String className, String[] args) throws Exception {
        Class<?> app = Class.forName(className, false, Host.class.getClassLoader());
        boolean listsWindows = Session.allWindows() != null;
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
                System.err.println("huella: the app's main failed: " + Session.message(e));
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

    private static Window waitForWindow(long timeout) throws Exception {
        long end = System.currentTimeMillis() + timeout;
        while (System.currentTimeMillis() < end) {
            if (launchFailed != null) {
                throw new IllegalStateException("the app failed to start: " + Session.message(launchFailed),
                        launchFailed);
            }
            try {
                Window w = Session.fx(Host::firstWindow, Math.max(1, end - System.currentTimeMillis()));
                if (w != null) {
                    return w;
                }
            } catch (IllegalStateException | TimeoutException notYet) {
                // the toolkit is not started yet, or busy starting the app
            }
            Thread.sleep(50);
        }
        throw new IllegalStateException("no window showed within " + timeout + " ms");
    }

    // The window to play in: on JavaFX 8 the first stage, else the first showing stage without an owner.
    private static Window firstWindow() {
        if (primary != null) {
            return primary.isShowing() ? primary : null;
        }
        return Session.firstStage();
    }
}
