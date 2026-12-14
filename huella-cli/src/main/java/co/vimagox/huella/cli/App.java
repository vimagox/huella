package co.vimagox.huella.cli;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/** The app scripts run in: one started fresh in a JVM of its own, or one already running with Huella's control open. */
interface App extends AutoCloseable {

    /** Starts the app, or connects to the running one when the config says {@code --attach}. */
    static App open(AppProcess.Config config) throws IOException {
        return config.attach != null ? AttachedApp.connect(config) : AppProcess.start(config);
    }

    /** The windows showing when it was ready, each with its title and whether it is the main one. */
    List<Object> windows();

    /** Sends one request and waits for its answer; an answer with {@code error} is thrown as an IOException. */
    Map<String, Object> call(Map<String, Object> request) throws IOException;

    boolean alive();

    /** Whether each open is a fresh app: false for a running one, which keeps its state between runs. */
    boolean fresh();

    /** Ends a fresh app; for a running one, only the connection. */
    @Override
    void close();
}
