package co.vimagox.huella.cli;

import co.vimagox.huella.control.Json;

import org.junit.After;
import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The MCP server as an agent sees it, against {@link FormApp} in a JVM of its own, headless. */
public class McpTest {

    private final ByteArrayOutputStream log = new ByteArrayOutputStream();
    private final Mcp mcp = new Mcp(config(), new ByteArrayInputStream(new byte[0]),
            Main.utf8(new ByteArrayOutputStream()), Main.utf8(log));
    private int ids;

    private static AppProcess.Config config() {
        AppProcess.Config c = new AppProcess.Config();
        c.app = FormApp.class.getName();
        c.classpath = System.getProperty("huella.test.classpath");
        c.headless = true;
        return c;
    }

    @After
    public void stopTheApp() {
        call("stop_app", Json.object());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> request(String method, Map<String, Object> params) {
        String answer = mcp.handle(Json.write(Json.object("jsonrpc", "2.0", "id", ++ids, "method", method,
                "params", params)));
        Map<String, Object> m = (Map<String, Object>) Json.parse(answer);
        assertEquals((long) ids, m.get("id"));
        return m;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> call(String tool, Map<String, Object> arguments) {
        Map<String, Object> m = request("tools/call", Json.object("name", tool, "arguments", arguments));
        assertNull(String.valueOf(m.get("error")), m.get("error"));
        return (Map<String, Object>) m.get("result");
    }

    @SuppressWarnings("unchecked")
    private static String text(Map<String, Object> result) {
        StringBuilder b = new StringBuilder();
        for (Object c : (List<Object>) result.get("content")) {
            Map<String, Object> m = (Map<String, Object>) c;
            if ("text".equals(m.get("type"))) {
                b.append(m.get("text")).append('\n');
            }
        }
        return b.toString();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void anAgentLearnsWhatTheServerOffers() {
        Map<String, Object> init = (Map<String, Object>) request("initialize", Json.object(
                "protocolVersion", "2025-06-18", "capabilities", Json.object(),
                "clientInfo", Json.object("name", "test", "version", "1"))).get("result");
        assertEquals("2025-06-18", init.get("protocolVersion"));
        assertEquals("huella", ((Map<String, Object>) init.get("serverInfo")).get("name"));
        assertTrue(String.valueOf(init.get("instructions")).contains("list_targets"));
        assertNull(mcp.handle("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));
        Map<String, Object> unknown = (Map<String, Object>) request("initialize", Json.object(
                "protocolVersion", "1999-01-01")).get("result");
        assertEquals(Mcp.VERSIONS.get(0), unknown.get("protocolVersion"));

        List<Object> tools = (List<Object>) ((Map<String, Object>) request("tools/list", Json.object()).get("result"))
                .get("tools");
        StringBuilder names = new StringBuilder();
        for (Object t : tools) {
            names.append(((Map<String, Object>) t).get("name")).append(' ');
        }
        assertEquals("guide list_targets run_script check_script start_app stop_app start_recording stop_recording ",
                names.toString());

        Map<String, Object> read = (Map<String, Object>) request("resources/read", Json.object("uri", Mcp.GUIDE_URI))
                .get("result");
        assertTrue(String.valueOf(read.get("contents")).contains("# Writing Huella scripts"));
        assertTrue(text(call("guide", Json.object())).startsWith("# Writing Huella scripts"));

        assertEquals(-32601L, ((Map<String, Object>) request("nothing", Json.object()).get("error")).get("code"));
        assertTrue(mcp.handle("{oops").contains("-32700"));
    }

    @Test
    public void checkScriptSaysWhereAScriptIsWrong() {
        Map<String, Object> ok = call("check_script", Json.object("script", CliTest.SAVE));
        assertEquals(false, ok.get("isError"));
        assertTrue(text(ok), text(ok).startsWith("ok: 3 steps; variables used: [name]"));
        Map<String, Object> bad = call("check_script", Json.object("script", "press\n"));
        assertEquals(true, bad.get("isError"));
        assertTrue(text(bad), text(bad).startsWith("line 1"));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void anAgentListsTargetsThenRunsStepsInTheSameApp() {
        String targets = text(call("list_targets", Json.object()));
        assertTrue(targets, targets.contains("#name"));
        assertTrue(targets, targets.contains("button \"Save\""));

        Map<String, Object> first = call("run_script", Json.object("script", "set #name to ${name}",
                "variables", Json.object("name", "Ana")));
        assertTrue(text(first), text(first).startsWith("PASSED"));
        // the same app, as the last step left it
        Map<String, Object> second = call("run_script", Json.object("script",
                "press button \"Save\"\nexpect #status shows \"Saved Ana\""));
        assertTrue(text(second), text(second).startsWith("PASSED"));

        Map<String, Object> failed = call("run_script", Json.object("script", "expect #status shows \"Saved Bea\"",
                "timeout_ms", 300));
        assertEquals(false, failed.get("isError"));
        assertTrue(text(failed),
                text(failed).contains("expected #status to show \"Saved Bea\", it shows \"Saved Ana\""));
        assertTrue(text(failed), text(failed).contains("\"failedAt\":1"));
        Map<String, Object> picture = (Map<String, Object>) ((List<Object>) failed.get("content")).get(2);
        assertEquals("image/png", picture.get("mimeType"));
        assertFalse(String.valueOf(picture.get("data")).isEmpty());

        Map<String, Object> fresh = call("run_script", Json.object("script", "expect #status shows \"Ready\"",
                "fresh", true));
        assertTrue(text(fresh), text(fresh).startsWith("PASSED"));
    }

    @Test
    public void recordingGivesTheStepsTakenByRobot() {
        call("start_app", Json.object());
        Map<String, Object> started = call("start_recording", Json.object());
        assertEquals(false, started.get("isError"));
        Assume.assumeFalse("JavaFX 8 has no robot: nothing a person does can be made here",
                CliTest.javafx8());
        Map<String, Object> ran = call("run_script", Json.object("script",
                "toggle checkbox \"Fresh\" on\npress button \"Save\"", "by_robot", true));
        assertTrue(text(ran), text(ran).startsWith("PASSED"));
        String script = text(call("stop_recording", Json.object()));
        assertTrue(script, script.startsWith("huella 1"));
        assertTrue(script, script.contains("toggle  checkbox \"Fresh\""));
        assertTrue(script, script.contains("press   button \"Save\""));
    }

    @Test
    public void aMissingArgumentIsAnInvalidParameter() {
        @SuppressWarnings("unchecked")
        Map<String, Object> error = (Map<String, Object>) request("tools/call",
                Json.object("name", "run_script", "arguments", Json.object())).get("error");
        assertEquals(-32602L, error.get("code"));
        assertTrue(String.valueOf(error.get("message")).contains("script is required"));
    }
}
