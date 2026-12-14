package co.vimagox.huella.cli;

import co.vimagox.huella.control.Json;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * The app, running in a JVM of its own with {@link Host} inside: started fresh for each run, so a run never begins
 * where another left off. Requests and answers go through the process's standard input and output.
 */
final class AppProcess implements App {

    /** How to start the app: on the command line, {@code --app}, {@code --classpath} and the rest. */
    static final class Config {
        String app;
        String classpath;
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        final List<String> jvmArgs = new ArrayList<>();
        final List<String> appArgs = new ArrayList<>();
        boolean headless;
        long startTimeout = 30_000;
        /** Not null to connect to a running app instead: its process id, or empty for the only one. */
        String attach;
        /** Where running apps are listed; null for {@link Attachments#defaultFolder()}. */
        java.nio.file.Path attachFolder;
        /** Where the app's own output goes; null for this process's standard error. */
        PrintStream log;
    }

    private final Process process;
    private final BufferedReader out;
    private final Writer in;
    private final PrintStream log;
    private final List<Object> windows;

    private AppProcess(Process process, PrintStream log, long startTimeout) throws IOException {
        this.process = process;
        this.log = log;
        this.out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        this.in = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
        // the host gives up on its own after the start timeout; this is for a JVM that hangs before it can say so
        java.util.concurrent.CountDownLatch answered = new java.util.concurrent.CountDownLatch(1);
        Thread watchdog = new Thread(() -> {
            try {
                if (!answered.await(startTimeout + 15_000, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException ignored) {
                // nothing to watch
            }
        }, "app start watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        Map<String, Object> ready;
        try {
            ready = read();
        } finally {
            answered.countDown();
        }
        if (!Boolean.TRUE.equals(ready.get("ready"))) {
            close();
            throw new IOException("the app did not start: " + ready.get("error"));
        }
        @SuppressWarnings("unchecked")
        List<Object> w = (List<Object>) ready.get("windows");
        this.windows = w;
    }

    /** Starts the app and waits until its first window shows. */
    static AppProcess start(Config c) throws IOException {
        if (c.app == null) {
            throw new IllegalArgumentException("--app names the app's main class");
        }
        List<String> command = new ArrayList<>();
        command.add(c.java);
        if (c.headless) {
            command.add("-Djava.awt.headless=true");
            command.add("-Dglass.platform=Monocle");
            command.add("-Dmonocle.platform=Headless");
            command.add("-Dprism.order=sw");
            command.add("-Dprism.text=t2k");
        }
        String own = System.getProperty("java.class.path");
        String classpath = c.classpath == null || c.classpath.isEmpty() ? own : c.classpath + File.pathSeparator + own;
        String extDirs = System.getProperty("java.ext.dirs");
        if (c.headless && extDirs != null) {
            // JavaFX 8 looks for Monocle beside itself, among the JDK's extensions, not on the classpath
            for (String entry : classpath.split(File.pathSeparator)) {
                File jar = new File(entry);
                if (jar.getName().contains("monocle") && jar.getParentFile() != null) {
                    command.add("-Djava.ext.dirs=" + extDirs + File.pathSeparator + jar.getParentFile());
                    break;
                }
            }
        }
        command.addAll(c.jvmArgs);
        command.add("-cp");
        command.add(classpath);
        command.add(Host.class.getName());
        command.add(String.valueOf(c.startTimeout));
        command.add(c.app);
        command.addAll(c.appArgs);
        ProcessBuilder pb = new ProcessBuilder(command);
        PrintStream log = c.log == null ? System.err : c.log;
        if (c.log == null) {
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }
        Process p = pb.start();
        if (c.log != null) {
            pump(p.getErrorStream(), log);
        }
        return new AppProcess(p, log, c.startTimeout);
    }

    @Override
    public List<Object> windows() {
        return windows;
    }

    @Override
    public Map<String, Object> call(Map<String, Object> request) throws IOException {
        in.write(Json.write(request));
        in.write('\n');
        in.flush();
        Map<String, Object> answer = read();
        if (answer.containsKey("error")) {
            throw new IOException(String.valueOf(answer.get("error")));
        }
        return answer;
    }

    @Override
    public boolean alive() {
        return process.isAlive();
    }

    @Override
    public boolean fresh() {
        return true;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> read() throws IOException {
        for (String line; (line = out.readLine()) != null; ) {
            if (line.startsWith(Host.MARK)) {
                return (Map<String, Object>) Json.parse(line.substring(Host.MARK.length()));
            }
            log.println(line);
        }
        int code;
        try {
            code = process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            code = -1;
        }
        throw new IOException("the app's process ended (exit code " + code + ")");
    }

    /** Asks the app to quit; ends its process if it does not within a few seconds. */
    @Override
    public void close() {
        try {
            if (process.isAlive()) {
                in.write("{\"op\":\"quit\"}\n");
                in.flush();
            }
        } catch (IOException ignored) {
            // already gone
        }
        try {
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }

    private static void pump(java.io.InputStream from, PrintStream to) {
        Thread t = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(from, StandardCharsets.UTF_8))) {
                for (String line; (line = r.readLine()) != null; ) {
                    to.println(line);
                }
            } catch (IOException ignored) {
                // the process ended
            }
        }, "app output");
        t.setDaemon(true);
        t.start();
    }
}
