package co.vimagox.huella.cli;

import co.vimagox.huella.control.Json;
import co.vimagox.huella.control.Session;
import co.vimagox.huella.Script;
import co.vimagox.huella.Step;
import co.vimagox.huella.format.ScriptFormat;
import co.vimagox.huella.format.ScriptSyntaxException;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * An MCP server on standard input and output (JSON-RPC 2.0, one message per line), for agents: the format's guide,
 * the app's targets, scripts run against the app, and recording. The app is the one the command line names; an agent
 * cannot start another. Nothing listens on the network.
 */
final class Mcp {

    static final List<String> VERSIONS = Arrays.asList("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05");
    static final String GUIDE_URI = "huella://guide";

    private static final String INSTRUCTIONS = "Huella runs scripts of readable steps (press, set, choose, expect...) "
            + "against one JavaFX app, the one this server was started with. Read the guide first (the tool guide, or "
            + "the resource huella://guide). list_targets shows what a step can name in the app's windows right now. "
            + "run_script plays steps in the app as it is; start_app gives a fresh app. A script that passes is a "
            + "regression test: save its text as a .huella file.";

    private static final String ATTACHED = "this server is attached to an app that was already running: it "
            + "cannot start it fresh; run steps that bring it back to where the script begins";

    private final AppProcess.Config config;
    private final BufferedReader in;
    private final PrintStream out;
    private final PrintStream log;
    private App app;

    Mcp(AppProcess.Config config, InputStream in, PrintStream out, PrintStream log) {
        this.config = config;
        this.in = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        this.out = out;
        this.log = log;
    }

    /** Answers messages until standard input closes; then stops the app. */
    int serve() throws IOException {
        if (config.app == null && config.attach == null) {
            throw new IllegalArgumentException("mcp needs --app, or --attach: the app it runs scripts against");
        }
        try {
            for (String line; (line = in.readLine()) != null; ) {
                if (!line.trim().isEmpty()) {
                    String answer = handle(line);
                    if (answer != null) {
                        out.println(answer);
                        out.flush();
                    }
                }
            }
        } finally {
            stopApp();
        }
        return 0;
    }

    /** One message in, its answer out, or null for a notification. */
    @SuppressWarnings("unchecked")
    String handle(String line) {
        Map<String, Object> message;
        try {
            Object parsed = Json.parse(line);
            if (!(parsed instanceof Map)) {
                return error(null, -32600, "a message is a JSON object");
            }
            message = (Map<String, Object>) parsed;
        } catch (IllegalArgumentException e) {
            return error(null, -32700, e.getMessage());
        }
        Object id = message.get("id");
        Object method = message.get("method");
        if (!(method instanceof String)) {
            // an answer to something this server never asks, or not a request: nothing to say
            return id == null ? null : error(id, -32600, "no method");
        }
        Map<String, Object> params = message.get("params") instanceof Map
                ? (Map<String, Object>) message.get("params") : Collections.<String, Object>emptyMap();
        if (!message.containsKey("id")) {
            return null;
        }
        try {
            switch ((String) method) {
                case "initialize":
                    return result(id, initialize(params));
                case "ping":
                    return result(id, Json.object());
                case "tools/list":
                    return result(id, Json.object("tools", tools()));
                case "tools/call":
                    return result(id, call(params));
                case "resources/list":
                    return result(id, Json.object("resources", Collections.singletonList(Json.object(
                            "uri", GUIDE_URI, "name", "guide", "title", "Writing Huella scripts",
                            "description", "The script format, for people and agents", "mimeType", "text/markdown"))));
                case "resources/read":
                    if (!GUIDE_URI.equals(params.get("uri"))) {
                        return error(id, -32002, "no resource " + params.get("uri"));
                    }
                    return result(id, Json.object("contents", Collections.singletonList(Json.object(
                            "uri", GUIDE_URI, "mimeType", "text/markdown", "text", ScriptFormat.guide()))));
                case "resources/templates/list":
                    return result(id, Json.object("resourceTemplates", Collections.emptyList()));
                case "prompts/list":
                    return result(id, Json.object("prompts", Collections.emptyList()));
                default:
                    return error(id, -32601, "no method " + method);
            }
        } catch (IllegalArgumentException e) {
            return error(id, -32602, e.getMessage());
        } catch (RuntimeException e) {
            e.printStackTrace(log);
            return error(id, -32603, Session.message(e));
        }
    }

    private Map<String, Object> initialize(Map<String, Object> params) {
        Object asked = params.get("protocolVersion");
        String version = VERSIONS.contains(asked) ? (String) asked : VERSIONS.get(0);
        return Json.object("protocolVersion", version,
                "capabilities", Json.object("tools", Json.object(), "resources", Json.object()),
                "serverInfo", Json.object("name", "huella", "title", "Huella", "version", version()),
                "instructions", INSTRUCTIONS);
    }

    private static String version() {
        String v = Mcp.class.getPackage().getImplementationVersion();
        return v == null ? "dev" : v;
    }

    // ---------------------------------------------------------------- tools

    private static List<Object> tools() {
        List<Object> tools = new ArrayList<>();
        tools.add(tool("guide", "The script format: steps, targets, options, variables, and how to write a good "
                + "script. Read it before writing a script.", Json.object()));
        tools.add(tool("list_targets", "What steps can name in the app's windows now: each target's name as a "
                + "script writes it, its role, how stable the name is, and what it shows. Starts the app if it is "
                + "not running.", Json.object()));
        tools.add(tool("run_script", "Plays a script (one step or many, in the format of the guide) in the app as "
                + "it is now, and reports each step; on a failure, which step, why, the names that came close, and a "
                + "picture of the window. Starts the app if it is not running.", Json.object(
                "script", prop("string", "The script's text"),
                "variables", Json.object("type", "object", "description", "Values for the script's ${variables}",
                        "additionalProperties", Json.object("type", "string")),
                "fresh", prop("boolean", "Start a fresh app first, so the script begins where the app starts"),
                "by_robot", prop("boolean", "Act with the real pointer and keys (JavaFX 11+)"),
                "timeout_ms", prop("integer", "How long each step waits for its target (default 5000)"),
                "diagnostics", prop("boolean", "Note on each step what no one sees: exceptions no one caught (they"
                        + " fail the run), the UI thread blocked; and answer expect window \"X\" is released. Each step"
                        + " then has findings, as fields, in the JSON report"),
                "show_messages", prop("boolean", "With diagnostics, show exceptions' messages, which may hold typed"
                        + " text")),
                "script"));
        tools.add(tool("check_script", "Reads a script without running it: its steps and variables, or the line "
                + "and column of an error.", Json.object("script", prop("string", "The script's text")), "script"));
        tools.add(tool("start_app", "Starts the app fresh, ending the running one, and lists its windows.",
                Json.object()));
        tools.add(tool("stop_app", "Ends the app.", Json.object()));
        tools.add(tool("start_recording", "Records what a person does in the app's windows from now on, as steps.",
                Json.object("hide_text", prop("boolean",
                        "Write typed text as ${text1}... and keep the values apart, as for a bug report"))));
        tools.add(tool("stop_recording", "Stops recording and gives the script recorded.", Json.object()));
        return tools;
    }

    private static Map<String, Object> tool(String name, String description, Map<String, Object> properties,
                                            String... required) {
        Map<String, Object> schema = Json.object("type", "object", "properties", properties);
        if (required.length > 0) {
            schema.put("required", Arrays.asList((Object[]) required));
        }
        return Json.object("name", name, "description", description, "inputSchema", schema);
    }

    private static Map<String, Object> prop(String type, String description) {
        return Json.object("type", type, "description", description);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> call(Map<String, Object> params) {
        String name = (String) params.get("name");
        Map<String, Object> args = params.get("arguments") instanceof Map
                ? (Map<String, Object>) params.get("arguments") : Collections.<String, Object>emptyMap();
        if (name == null) {
            throw new IllegalArgumentException("tools/call needs a name");
        }
        try {
            switch (name) {
                case "guide":
                    return text(ScriptFormat.guide(), false);
                case "check_script":
                    return check(string(args, "script"));
                case "list_targets":
                    return text(Main.listing(app().call(Json.object("op", "targets"))), false);
                case "run_script":
                    return run(args);
                case "start_app":
                    if (config.attach != null) {
                        return text(ATTACHED, true);
                    }
                    stopApp();
                    return text("started; windows: " + Json.write(app().windows()), false);
                case "stop_app":
                    boolean was = app != null;
                    stopApp();
                    return text(config.attach != null ? "disconnected; the app keeps running"
                            : was ? "stopped" : "the app was not running", false);
                case "start_recording":
                    app().call(Json.object("op", "record", "hideText", Boolean.TRUE.equals(args.get("hide_text"))));
                    return text("recording: the steps are written as the person works; stop_recording gives them",
                            false);
                case "stop_recording": {
                    Map<String, Object> answer = app().call(Json.object("op", "stop"));
                    StringBuilder b = new StringBuilder(String.valueOf(answer.get("script")));
                    Map<String, Object> hidden = (Map<String, Object>) answer.get("hidden");
                    if (hidden != null && !hidden.isEmpty()) {
                        b.append("\n# hidden values, given to a run as variables: ").append(Json.write(hidden))
                                .append('\n');
                    }
                    for (Object w : (List<Object>) answer.get("warnings")) {
                        b.append("\n# warning: ").append(w);
                    }
                    return text(b.toString(), false);
                }
                default:
                    throw new IllegalArgumentException("no tool " + name);
            }
        } catch (IOException e) {
            // the app could not start, or ended: the agent reads why and may start it again
            if (app != null && !app.alive()) {
                app = null;
            }
            return text(e.getMessage(), true);
        } catch (ScriptSyntaxException e) {
            return text(e.getMessage(), true);
        }
    }

    private Map<String, Object> run(Map<String, Object> args) throws IOException {
        String script = string(args, "script");
        ScriptFormat.read(script);
        if (Boolean.TRUE.equals(args.get("fresh"))) {
            if (config.attach != null) {
                return text(ATTACHED, true);
            }
            stopApp();
        }
        Map<String, Object> request = Json.object("op", "play", "script", script,
                "variables", args.get("variables") instanceof Map ? args.get("variables") : Json.object(),
                "robot", Boolean.TRUE.equals(args.get("by_robot")));
        if (args.get("timeout_ms") instanceof Number) {
            request.put("timeout", args.get("timeout_ms"));
        }
        if (Boolean.TRUE.equals(args.get("diagnostics"))) {
            request.put("diagnostics", Boolean.TRUE.equals(args.get("show_messages")) ? "messages" : true);
        }
        Map<String, Object> answer = app().call(request);
        boolean passed = Boolean.TRUE.equals(answer.get("passed"));
        List<Object> content = new ArrayList<>();
        content.add(Json.object("type", "text", "text", (passed ? "PASSED\n" : "FAILED\n") + answer.get("text")));
        content.add(Json.object("type", "text", "text", Json.write(answer.get("report"))));
        if (answer.get("picture") != null) {
            content.add(Json.object("type", "image", "data", answer.get("picture"), "mimeType", "image/png"));
        }
        return Json.object("content", content, "isError", false);
    }

    private static Map<String, Object> check(String text) {
        Script s = ScriptFormat.read(text);
        int steps = 0;
        for (Step step : s.steps()) {
            if (step.kind() != Step.Kind.COMMENT) {
                steps++;
            }
        }
        return text("ok: " + steps + (steps == 1 ? " step" : " steps") + "; variables used: " + s.variablesUsed()
                + "; with defaults: " + s.variables().keySet(), false);
    }

    private static String string(Map<String, Object> args, String name) {
        Object v = args.get(name);
        if (!(v instanceof String)) {
            throw new IllegalArgumentException(name + " is required, as text");
        }
        return (String) v;
    }

    private static Map<String, Object> text(String text, boolean error) {
        return Json.object("content", Collections.singletonList(Json.object("type", "text", "text", text)),
                "isError", error);
    }

    // ---------------------------------------------------------------- the app

    private App app() throws IOException {
        if (app != null && !app.alive()) {
            app = null;
        }
        if (app == null) {
            app = App.open(config);
        }
        return app;
    }

    private void stopApp() {
        if (app != null) {
            app.close();
            app = null;
        }
    }

    // ---------------------------------------------------------------- JSON-RPC

    private static String result(Object id, Object result) {
        return Json.write(Json.object("jsonrpc", "2.0", "id", id, "result", result));
    }

    private static String error(Object id, int code, String message) {
        return Json.write(Json.object("jsonrpc", "2.0", "id", id, "error", Json.object("code", code,
                "message", message)));
    }
}
