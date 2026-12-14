package co.vimagox.huella.attach;

import co.vimagox.huella.cli.Attachments;
import co.vimagox.huella.cli.Session;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;

/**
 * The running app's door for {@code huella --attach}: a socket on the loopback address only, and a file for this user
 * alone that holds its port and a random token. A client sends the token first; one that does not is closed. Then
 * each line is a request of {@link Session}, answered by one line. The file is removed when the app ends.
 */
public final class Control {

    private final ServerSocket server;
    private final String token;
    private final Path file;
    private final Session session = new Session(Session::firstStage);
    private final PrintStream log;
    private final Thread cleanup;

    private Control(ServerSocket server, String token, Path file, PrintStream log) {
        this.server = server;
        this.token = token;
        this.file = file;
        this.log = log;
        this.cleanup = new Thread(this::removeFile, "huella-attach cleanup");
    }

    static Control open(Path folder, PrintStream log) throws IOException {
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
        Control control = new Control(server, token.toString(), file, log);
        Runtime.getRuntime().addShutdownHook(control.cleanup);
        Thread accept = new Thread(control::accept, "huella-attach accept");
        accept.setDaemon(true);
        accept.start();
        log.println("huella-attach: huella --attach " + pid() + " reaches this app (from this machine only)");
        return control;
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
            Thread t = new Thread(() -> serve(s), "huella-attach client");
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
            log.println("huella-attach: a connection ended: " + e.getMessage());
        }
    }

    // The process id, from the JVM's name ("pid@host") on Java 8; ProcessHandle is 9 and later.
    private static String pid() {
        String name = ManagementFactory.getRuntimeMXBean().getName();
        int at = name.indexOf('@');
        return at > 0 ? name.substring(0, at) : name;
    }

    private static String appName() {
        String command = System.getProperty("sun.java.command");
        if (command != null && !command.trim().isEmpty()) {
            return command.trim().split("\\s+")[0];
        }
        return "a JavaFX app";
    }
}
