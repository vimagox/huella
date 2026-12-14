package co.vimagox.huella.cli;

import co.vimagox.huella.control.Attachments;
import co.vimagox.huella.control.Control;
import co.vimagox.huella.control.Json;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** An app already running with Huella's control open, reached on this machine with its token. */
final class AttachedApp implements App {

    private final Socket socket;
    private final BufferedReader in;
    private final Writer out;
    private final List<Object> windows;

    private AttachedApp(Socket socket, BufferedReader in, Writer out, List<Object> windows) {
        this.socket = socket;
        this.in = in;
        this.out = out;
        this.windows = windows;
    }

    /** Connects to the app {@code --attach} names by its process id, or to the only one running. */
    static AttachedApp connect(AppProcess.Config c) throws IOException {
        Path folder = c.attachFolder != null ? c.attachFolder : Attachments.defaultFolder();
        List<Attachments.Entry> entries = Attachments.list(folder);
        List<String> reasons = new ArrayList<>();
        List<AttachedApp> connected = new ArrayList<>();
        for (Attachments.Entry e : entries) {
            if (!c.attach.isEmpty() && !c.attach.equals(e.pid)) {
                continue;
            }
            try {
                connected.add(connect(e));
            } catch (IOException x) {
                reasons.add(e.pid + ": " + x.getMessage());
            }
        }
        if (connected.size() == 1) {
            return connected.get(0);
        }
        for (AttachedApp a : connected) {
            a.close();
        }
        if (connected.size() > 1) {
            StringBuilder pids = new StringBuilder();
            for (Attachments.Entry e : entries) {
                pids.append(pids.length() == 0 ? "" : ", ").append(e.pid).append(" (").append(e.app).append(')');
            }
            throw new IOException("several apps have Huella's control open: " + pids
                    + "; --attach PID names one");
        }
        throw new IOException((c.attach.isEmpty() ? "no app has Huella's control open"
                : "no app " + c.attach + " has Huella's control open")
                + " (in " + folder + (reasons.isEmpty() ? "" : "; " + String.join("; ", reasons))
                + "); an app that includes Huella opens it with Control.start, any other is started with"
                + " -javaagent:huella-attach.jar=control");
    }

    @SuppressWarnings("unchecked")
    private static AttachedApp connect(Attachments.Entry e) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), e.port), 2000);
            s.setSoTimeout(10_000);
            BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            Writer out = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
            out.write(e.token + "\n");
            out.flush();
            String line = in.readLine();
            if (line == null) {
                throw new IOException("the app closed the connection");
            }
            Map<String, Object> ready = (Map<String, Object>) Json.parse(line);
            if (!Boolean.TRUE.equals(ready.get("ready"))) {
                throw new IOException(String.valueOf(ready.get("error")));
            }
            // a step waits within its own timeout; a whole script may take long
            s.setSoTimeout(0);
            return new AttachedApp(s, in, out, (List<Object>) ready.get("windows"));
        } catch (IOException | RuntimeException x) {
            s.close();
            throw x instanceof IOException ? (IOException) x : new IOException(x.getMessage(), x);
        }
    }

    @Override
    public List<Object> windows() {
        return windows;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Map<String, Object> call(Map<String, Object> request) throws IOException {
        out.write(Json.write(request) + "\n");
        out.flush();
        String line = in.readLine();
        if (line == null) {
            throw new IOException("the app closed the connection");
        }
        Map<String, Object> answer = (Map<String, Object>) Json.parse(line);
        if (answer.containsKey("error")) {
            throw new IOException(String.valueOf(answer.get("error")));
        }
        return answer;
    }

    @Override
    public boolean alive() {
        return !socket.isClosed();
    }

    @Override
    public boolean fresh() {
        return false;
    }

    /** Ends the connection; the app keeps running. */
    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException ignored) {
            // closed already
        }
    }
}
