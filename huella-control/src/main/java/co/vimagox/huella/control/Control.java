package co.vimagox.huella.control;

import javafx.stage.Window;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * The running app's door for {@code huella --attach} and {@code huella mcp --attach}: a socket on the loopback address
 * only, and a file for this user alone that holds its port and a random token. A client sends the token first; one
 * that does not is closed. Then each line is a request of {@link Session}, answered by one line. The file is removed
 * when the app ends or the control is closed.
 *
 * <p>An app that includes Huella opens it itself, when the person allows it: {@code Control.start(stage)}. The Java
 * agent opens it with its {@code control} option. Nothing listens until one of them does.
 */
public final class Control {

    private final ServerSocket server;
    private final String token;
    private final Path file;
    private final Session session;
    private final PrintStream log;
    private final Thread cleanup;

    private Control(ServerSocket server, String token, Path file, Window main, PrintStream log) {
        this.server = server;
        this.token = token;
        this.file = file;
        this.log = log;
        this.session = new Session(() -> main != null && main.isShowing() ? main : Session.firstStage());
        this.cleanup = new Thread(this::removeFile, "huella control cleanup");
    }

    /**
     * Opens the control for this app, with the file in {@code ~/.huella/attach}. {@code main} is the window scripts
     * play in first; on JavaFX 8, which lists no windows, the only one a client sees. Messages go to standard error.
     */
    public static Control start(Window main) throws IOException {
        return start(main, null, System.err);
    }

    /**
     * Opens the control for this app. {@code main} may be null on JavaFX 9 and later: the first window of the app's
     * own is used. {@code folder} null means {@code ~/.huella/attach}. Messages, as where to reach it, go to
     * {@code log}. Any thread.
     */
    public static Control start(Window main, Path folder, PrintStream log) throws IOException {
        ServerSocket server = new ServerSocket(0, 4, InetAddress.getLoopbackAddress());
        byte[] random = new byte[24];
        new SecureRandom().nextBytes(random);
        StringBuilder token = new StringBuilder();
        for (byte b : random) {
            token.append(String.format("%02x", b & 0xff));
        }
        Path file;
        try {
            file = Attachments.publish(folder != null ? folder : Attachments.defaultFolder(), pid(),
                    server.getLocalPort(), token.toString(), appName());
        } catch (IOException e) {
            server.close();
            throw e;
        }
        Control control = new Control(server, token.toString(), file, main, log);
        Runtime.getRuntime().addShutdownHook(control.cleanup);
        Thread accept = new Thread(control::accept, "huella control");
        accept.setDaemon(true);
        accept.start();
        log.println("huella: huella --attach " + pid() + " reaches this app (from this machine only)");
        return control;
    }
    /** Keeps diagnostics on for every play through this control: the agent's {@code diagnostics}. Null: off. */
    public Control diagnostics(co.vimagox.huella.diagnostics.Diagnostics always) {
        session.diagnostics(always);
        return this;
    }


    /** The file that says how to reach this app. */
    public Path file() {
        return file;
    }

    /** Stops answering and removes the file. */
    public void close() {
        try {
            server.close();
        } catch (IOException ignored) {
            // closed already
        }
        removeFile();
        try {
            Runtime.getRuntime().removeShutdownHook(cleanup);
        } catch (IllegalStateException shuttingDown) {
            // the hook is running
        }
    }

    private void removeFile() {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // nothing more to do
        }
    }

    private void accept() {
        while (!server.isClosed()) {
            Socket s;
            try {
                s = server.accept();
            } catch (IOException e) {
                return;
            }
            Thread t = new Thread(() -> serve(s), "huella control client");
            t.setDaemon(true);
            t.start();
        }
    }

    private void serve(Socket s) {
        try (Socket socket = s) {
            if (!socket.getInetAddress().isLoopbackAddress()) {
                return;
            }
            socket.setSoTimeout(10_000);
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(),
                    StandardCharsets.UTF_8));
            Writer out = new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8);
            String given = in.readLine();
            if (given == null || !MessageDigest.isEqual(given.trim().getBytes(StandardCharsets.UTF_8),
                    token.getBytes(StandardCharsets.UTF_8))) {
                out.write("{\"ready\":false,\"error\":\"not the token of this app\"}\n");
                out.flush();
                return;
            }
            socket.setSoTimeout(0);
            out.write(session.ready() + "\n");
            out.flush();
            for (String line; (line = in.readLine()) != null; ) {
                if (line.trim().isEmpty()) {
                    continue;
                }
                if (Session.isQuit(line)) {
                    // a client leaving: the app is not its to end
                    out.write("{\"bye\":true}\n");
                    out.flush();
                    return;
                }
                out.write(session.answer(line) + "\n");
                out.flush();
            }
        } catch (Exception e) {
            log.println("huella: a connection ended: " + e.getMessage());
        }
    }

    // The process id: ProcessHandle on 9 and later, in java.base, so a runtime trimmed by jlink needs no more;
    // on 8, the JVM's name ("pid@host"). Both by reflection, as the bytecode is Java 8's.
    static String pid() {
        try {
            Class<?> handle = Class.forName("java.lang.ProcessHandle");
            Object current = handle.getMethod("current").invoke(null);
            return String.valueOf(handle.getMethod("pid").invoke(current));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError onJava8) {
            try {
                Object bean = Class.forName("java.lang.management.ManagementFactory")
                        .getMethod("getRuntimeMXBean").invoke(null);
                String name = (String) Class.forName("java.lang.management.RuntimeMXBean")
                        .getMethod("getName").invoke(bean);
                int at = name.indexOf('@');
                return at > 0 ? name.substring(0, at) : name;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                throw new IllegalStateException("this JVM does not say its process id", e);
            }
        }
    }

    private static String appName() {
        String command = System.getProperty("sun.java.command");
        if (command != null && !command.trim().isEmpty()) {
            return command.trim().split("\\s+")[0];
        }
        return "a JavaFX app";
    }
}
