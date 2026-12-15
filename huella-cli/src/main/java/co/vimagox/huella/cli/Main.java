package co.vimagox.huella.cli;

import co.vimagox.huella.control.Attachments;
import co.vimagox.huella.control.Control;
import co.vimagox.huella.control.Json;
import co.vimagox.huella.Script;
import co.vimagox.huella.Table;
import co.vimagox.huella.format.ScriptFormat;
import co.vimagox.huella.format.ScriptSyntaxException;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The {@code huella} command line. Exit codes: 0 every run passed, 1 one failed, 2 the command was wrong. */
public final class Main {

    static final String USAGE = String.join("\n",
            "huella: runs scripts of readable steps against a JavaFX app.",
            "",
            "  huella run SCRIPT|FOLDER...  APP [--table CSV] [--var NAME=VALUE]... [--robot] [--timeout 5s]",
            "                               [--json] [--pictures FOLDER] [--diagnostics[=messages]]",
            "  huella targets APP [--after SCRIPT] [--json]",
            "  huella expand SCRIPT --table CSV [--out FOLDER]",
            "  huella check SCRIPT...",
            "  huella guide",
            "  huella mcp APP",
            "  huella attached",
            "",
            "APP is how to start the app, each in a JVM of its own:",
            "  --app CLASS          its main class: a javafx.application.Application (any class with main on 9+)",
            "  --classpath PATH     its classes and libraries, JavaFX too on 11+ (-cp)",
            "  --jvm-arg ARG        an argument for its JVM, as many as needed",
            "  --java PATH          the java to run it with (this one by default)",
            "  --headless           with Monocle, which must be on its classpath: no window on the screen",
            "  --start-timeout 30s  how long to wait for its first window",
            "  -- ARGS...           its own arguments",
            "or, for an app already running with Huella's control open (Control.start, or the agent's control):",
            "  --attach [PID]       that app, by its process id when several run; runs do not start it fresh",
            "",
            "run starts the app fresh for each script and each row of the table, and plays the script in it.",
            "--diagnostics notes on each step what no one sees: exceptions no one caught (they fail the run),",
            "the UI thread blocked, and answers expect window \"X\" is released; =messages shows exceptions'",
            "messages, which may hold typed text.",
            "targets lists what steps can name in the app's windows. expand writes one script per row, the row's",
            "values as its variables. check reads scripts without running them. guide prints the format.",
            "mcp serves the same over the Model Context Protocol on standard input and output, for agents.",
            "attached lists the running apps --attach can reach.");

    private Main() {
    }

    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(System.out, true, "UTF-8");
        PrintStream err = new PrintStream(System.err, true, "UTF-8");
        System.exit(run(args, System.in, out, err));
    }

    /** Runs one command; what {@code main} does, without exiting. */
    public static int run(String[] args, InputStream in, PrintStream out, PrintStream err) {
        if (args.length == 0 || "help".equals(args[0]) || "--help".equals(args[0]) || "-h".equals(args[0])) {
            (args.length == 0 ? err : out).println(USAGE);
            return args.length == 0 ? 2 : 0;
        }
        Args a;
        try {
            a = new Args(args);
        } catch (IllegalArgumentException e) {
            err.println("huella: " + e.getMessage());
            return 2;
        }
        try {
            switch (a.command) {
                case "run":
                    return runScripts(a, out, err);
                case "targets":
                    return targets(a, out);
                case "expand":
                    return expand(a, out);
                case "check":
                    return check(a, out, err);
                case "guide":
                    out.print(ScriptFormat.guide());
                    return 0;
                case "attached":
                    return attached(a, out);
                case "mcp":
                    a.app.log = err;
                    return new Mcp(a.app, in, out, err).serve();
                default:
                    err.println("huella: no command " + a.command + "\n\n" + USAGE);
                    return 2;
            }
        } catch (IllegalArgumentException e) {
            // a wrong option, a missing file, a script or table that cannot be read
            err.println("huella: " + e.getMessage());
            return 2;
        } catch (IOException e) {
            err.println("huella: " + e.getMessage());
            return 1;
        }
    }

    // ---------------------------------------------------------------- run

    private static int runScripts(Args a, PrintStream out, PrintStream err) throws IOException {
        List<Path> files = scripts(a.files);
        Table table = a.table == null ? null : Table.csv(read(a.table));
        List<Map<String, String>> rows = table == null
                ? Collections.singletonList(Collections.<String, String>emptyMap()) : table.rows();
        List<Object> runs = new ArrayList<>();
        int passed = 0;
        int count = 0;
        for (Path file : files) {
            String text = read(file);
            try {
                ScriptFormat.read(text);
            } catch (ScriptSyntaxException e) {
                throw new IllegalArgumentException(file + ": " + e.getMessage(), e);
            }
            for (int r = 0; r < rows.size(); r++) {
                Map<String, String> values = new LinkedHashMap<>(a.vars);
                values.putAll(rows.get(r));
                String label = file + (table == null ? "" : " row " + (r + 1) + " " + rows.get(r));
                Map<String, Object> run = Json.object("script", file.toString(), "row", table == null ? null : r + 1,
                        "values", table == null ? null : rows.get(r));
                Map<String, Object> answer;
                try (App app = App.open(a.app)) {
                    answer = app.call(Json.object("op", "play", "script", text, "variables", values,
                            "robot", a.robot, "timeout", a.timeout, "diagnostics", a.diagnostics));
                } catch (IOException e) {
                    answer = Json.object("passed", false, "text", "failed: " + e.getMessage() + "\n",
                            "report", Json.object("passed", false, "reason", e.getMessage(), "steps",
                                    Collections.emptyList()));
                }
                count++;
                boolean ok = Boolean.TRUE.equals(answer.get("passed"));
                if (ok) {
                    passed++;
                }
                run.put("passed", ok);
                Object report = answer.get("report");
                run.put("report", report instanceof Map ? report : Json.parse(String.valueOf(report)));
                if (!ok && answer.get("picture") != null && a.pictures != null) {
                    Files.createDirectories(a.pictures);
                    Path png = a.pictures.resolve(pictureName(file, table == null ? 0 : r + 1));
                    Files.write(png, Base64.getDecoder().decode((String) answer.get("picture")));
                    run.put("picture", png.toString());
                }
                runs.add(run);
                if (!a.json) {
                    out.println((ok ? "PASS  " : "FAIL  ") + label);
                    // with diagnostics, a run that passed may still have findings to show
                    if (!ok || a.diagnostics != null && hasNotes(run.get("report"))) {
                        for (String line : String.valueOf(answer.get("text")).split("\n")) {
                            out.println("      " + line);
                        }
                        if (run.containsKey("picture")) {
                            out.println("      picture: " + run.get("picture"));
                        }
                    }
                }
            }
        }
        if (a.json) {
            out.println(Json.write(Json.object("passed", passed == count, "runs", runs)));
        } else {
            out.println(passed + " of " + count + (count == 1 ? " run" : " runs") + " passed");
        }
        return passed == count ? 0 : 1;
    }

    private static boolean hasNotes(Object report) {
        if (!(report instanceof Map)) {
            return false;
        }
        Object steps = ((Map<?, ?>) report).get("steps");
        if (steps instanceof List) {
            for (Object s : (List<?>) steps) {
                if (s instanceof Map && ((Map<?, ?>) s).get("notes") != null) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String pictureName(Path file, int row) {
        String name = file.getFileName().toString().replaceFirst("\\.huella$", "");
        return name + (row == 0 ? "" : "-" + row) + ".png";
    }

    /** The scripts named: files as given, folders as every {@code .huella} file in them, in order. */
    private static List<Path> scripts(List<String> names) throws IOException {
        if (names.isEmpty()) {
            throw new IllegalArgumentException("no script named");
        }
        List<Path> files = new ArrayList<>();
        for (String name : names) {
            Path p = Paths.get(name);
            if (Files.isDirectory(p)) {
                try (Stream<Path> walk = Files.walk(p)) {
                    List<Path> found = walk.filter(f -> f.toString().endsWith(".huella") && Files.isRegularFile(f))
                            .sorted().collect(Collectors.toList());
                    if (found.isEmpty()) {
                        throw new IllegalArgumentException("no .huella file in " + p);
                    }
                    files.addAll(found);
                }
            } else if (Files.isRegularFile(p)) {
                files.add(p);
            } else {
                throw new IllegalArgumentException("no such file: " + p);
            }
        }
        return files;
    }

    // ---------------------------------------------------------------- targets

    private static int targets(Args a, PrintStream out) throws IOException {
        try (App app = App.open(a.app)) {
            if (a.after != null) {
                Map<String, Object> played = app.call(Json.object("op", "play", "script", read(a.after),
                        "variables", a.vars, "robot", a.robot, "timeout", a.timeout));
                if (!Boolean.TRUE.equals(played.get("passed"))) {
                    out.print(played.get("text"));
                    return 1;
                }
            }
            Map<String, Object> answer = app.call(Json.object("op", "targets"));
            out.print(a.json ? Json.write(answer) + "\n" : listing(answer));
            return 0;
        }
    }

    /** Targets as text: per window, one line per target with its name, role, stability and what it shows. */
    @SuppressWarnings("unchecked")
    static String listing(Map<String, Object> answer) {
        StringBuilder b = new StringBuilder();
        for (Object o : (List<Object>) answer.get("windows")) {
            Map<String, Object> w = (Map<String, Object>) o;
            List<Object> targets = (List<Object>) w.get("targets");
            b.append(b.length() == 0 ? "" : "\n").append("window ")
                    .append(w.get("title") == null ? "(untitled)" : quote(String.valueOf(w.get("title"))))
                    .append(Boolean.TRUE.equals(w.get("main")) ? ", the main one" : "")
                    .append(": ").append(targets.size()).append(targets.size() == 1 ? " target\n" : " targets\n");
            int width = 0;
            for (Object t : targets) {
                width = Math.max(width, String.valueOf(((Map<String, Object>) t).get("name")).length());
            }
            width = Math.min(width, 40);
            for (Object t : targets) {
                Map<String, Object> m = (Map<String, Object>) t;
                String name = String.valueOf(m.get("name"));
                b.append("  ").append(pad(name, width)).append("  ").append(pad(String.valueOf(m.get("role")), 10))
                        .append("  ").append(pad(String.valueOf(m.get("stability")), 8));
                if (m.get("shows") != null) {
                    b.append("  shows ").append(quote(String.valueOf(m.get("shows"))));
                }
                b.append('\n');
            }
        }
        return b.toString();
    }

    private static String pad(String s, int width) {
        StringBuilder b = new StringBuilder(s);
        while (b.length() < width) {
            b.append(' ');
        }
        return b.toString();
    }

    private static String quote(String s) {
        String shown = s.length() > 60 ? s.substring(0, 57) + "..." : s;
        return "\"" + shown.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }

    /** The running apps that {@code --attach} can reach, one per line: process id, then the app. */
    private static int attached(Args a, PrintStream out) throws IOException {
        java.nio.file.Path folder = a.app.attachFolder != null ? a.app.attachFolder : Attachments.defaultFolder();
        List<Attachments.Entry> entries = Attachments.list(folder);
        for (Attachments.Entry e : entries) {
            out.println(e.pid + "  " + e.app);
        }
        if (entries.isEmpty()) {
            out.println("no app has Huella's control open");
        }
        return 0;
    }

    // ---------------------------------------------------------------- expand, check

    /** One script per row of the table, the row's values as the script's variables. */
    private static int expand(Args a, PrintStream out) throws IOException {
        if (a.files.size() != 1 || a.table == null) {
            throw new IllegalArgumentException("expand takes one script and --table");
        }
        Path file = Paths.get(a.files.get(0));
        Script script = ScriptFormat.read(read(file));
        Table table = Table.csv(read(a.table));
        String base = file.getFileName().toString().replaceFirst("\\.huella$", "");
        int r = 0;
        for (Map<String, String> row : table.rows()) {
            r++;
            Script.Builder b = script.toBuilder();
            for (Map.Entry<String, String> e : row.entrySet()) {
                b.variable(e.getKey(), e.getValue());
            }
            String text = ScriptFormat.write(b.build());
            String name = base + "-" + r + ".huella";
            if (a.out != null) {
                Files.createDirectories(a.out);
                Files.write(a.out.resolve(name), text.getBytes(StandardCharsets.UTF_8));
                out.println(a.out.resolve(name));
            } else {
                out.print((r == 1 ? "" : "\n") + "==> " + name + " <==\n" + text);
            }
        }
        return 0;
    }

    private static int check(Args a, PrintStream out, PrintStream err) throws IOException {
        int bad = 0;
        for (Path file : scripts(a.files)) {
            try {
                Script s = ScriptFormat.read(read(file));
                long steps = s.steps().stream().filter(st -> st.kind() != co.vimagox.huella.Step.Kind.COMMENT)
                        .count();
                out.println("ok    " + file + ": " + steps + (steps == 1 ? " step" : " steps")
                        + (s.variablesUsed().isEmpty() ? "" : "; variables " + s.variablesUsed()));
            } catch (ScriptSyntaxException e) {
                bad++;
                out.println("error " + file + ": " + e.getMessage());
            }
        }
        return bad == 0 ? 0 : 1;
    }

    static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }

    // ---------------------------------------------------------------- arguments

    /** The command line, read once: the command, then options and names in any order. */
    static final class Args {
        final String command;
        final AppProcess.Config app = new AppProcess.Config();
        final List<String> files = new ArrayList<>();
        final Map<String, String> vars = new LinkedHashMap<>();
        Path table;
        Path after;
        Path out;
        Path pictures;
        boolean robot;
        boolean json;
        Long timeout;
        Object diagnostics;

        Args(String[] args) {
            command = args[0];
            for (int i = 1; i < args.length; i++) {
                String arg = args[i];
                switch (arg) {
                    case "--":
                        for (i++; i < args.length; i++) {
                            app.appArgs.add(args[i]);
                        }
                        break;
                    case "--app":
                        app.app = value(args, ++i, arg);
                        break;
                    case "--classpath":
                    case "-cp":
                        app.classpath = value(args, ++i, arg);
                        break;
                    case "--jvm-arg":
                        app.jvmArgs.add(value(args, ++i, arg));
                        break;
                    case "--java":
                        app.java = value(args, ++i, arg);
                        break;
                    case "--attach":
                        app.attach = i + 1 < args.length && args[i + 1].matches("\\d+") ? args[++i] : "";
                        break;
                    case "--attach-folder":
                        app.attachFolder = Paths.get(value(args, ++i, arg));
                        break;
                    case "--headless":
                        app.headless = true;
                        break;
                    case "--start-timeout":
                        app.startTimeout = millis(value(args, ++i, arg));
                        break;
                    case "--table":
                        table = Paths.get(value(args, ++i, arg));
                        break;
                    case "--var": {
                        String v = value(args, ++i, arg);
                        int eq = v.indexOf('=');
                        if (eq <= 0) {
                            throw new IllegalArgumentException("--var takes NAME=VALUE, not " + v);
                        }
                        vars.put(v.substring(0, eq), v.substring(eq + 1));
                        break;
                    }
                    case "--after":
                        after = Paths.get(value(args, ++i, arg));
                        break;
                    case "--out":
                        out = Paths.get(value(args, ++i, arg));
                        break;
                    case "--pictures":
                        pictures = Paths.get(value(args, ++i, arg));
                        break;
                    case "--robot":
                        robot = true;
                        break;
                    case "--json":
                        json = true;
                        break;
                    case "--timeout":
                        timeout = millis(value(args, ++i, arg));
                        break;
                    case "--diagnostics":
                        diagnostics = true;
                        break;
                    case "--diagnostics=messages":
                        diagnostics = "messages";
                        break;
                    default:
                        if (arg.startsWith("-")) {
                            throw new IllegalArgumentException("no option " + arg + "; huella help lists them");
                        }
                        files.add(arg);
                }
            }
        }

        private static String value(String[] args, int i, String option) {
            if (i >= args.length) {
                throw new IllegalArgumentException(option + " needs a value");
            }
            return args[i];
        }
    }

    /** A duration: {@code 500ms}, {@code 5s}, {@code 2m}, or milliseconds. */
    static long millis(String text) {
        try {
            if (text.endsWith("ms")) {
                return Long.parseLong(text.substring(0, text.length() - 2));
            }
            if (text.endsWith("s")) {
                return Math.round(Double.parseDouble(text.substring(0, text.length() - 1)) * 1000);
            }
            if (text.endsWith("m")) {
                return Math.round(Double.parseDouble(text.substring(0, text.length() - 1)) * 60_000);
            }
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("not a duration: " + text + " (500ms, 5s, 2m)");
        }
    }

    public static PrintStream utf8(java.io.OutputStream out) {
        try {
            return new PrintStream(out, true, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
