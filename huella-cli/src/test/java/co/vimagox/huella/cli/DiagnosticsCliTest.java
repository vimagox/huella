package co.vimagox.huella.cli;

import co.vimagox.huella.control.Json;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Diagnostics from the command line and the MCP server, on the demo app in a JVM of its own, headless. */
public class DiagnosticsCliTest {

    static final String DEMO = "co.vimagox.huella.demo.DemoApp";
    static final String STALL = "press menu \"Tools › Recalculate\"\nexpect #status shows \"Recalculated\"\n";
    static final String HIDDEN = STALL + "press menu \"Tools › Refresh\"\nexpect #status shows \"Refreshed\"\n";

    @Test
    public void runWithDiagnosticsShowsWhatNoOneSees() throws Exception {
        Path dir = Files.createTempDirectory("huella-diagnostics");
        Path stall = CliTest.file(dir, "stall.huella", STALL);
        Path hidden = CliTest.file(dir, "hidden.huella", HIDDEN);

        CliTest.Ran without = CliTest.huella(CliTest.withApp(DEMO, "run", hidden.toString()));
        assertEquals("without diagnostics no one sees it: " + without, 0, without.code);

        CliTest.Ran ran = CliTest.huella(CliTest.withApp(DEMO, "run", stall.toString(), hidden.toString(),
                "--diagnostics"));
        System.out.println("CLI java " + System.getProperty("java.specification.version") + "\n" + ran.out);
        assertEquals(ran.toString(), 1, ran.code);
        assertTrue("a run that passed shows its findings: " + ran, ran.out.contains("PASS  " + stall
                + "\n      ok     1  press menu \"Tools › Recalculate\"\n                 the UI thread was blocked "));
        assertTrue(ran.toString(), ran.out.contains("FAIL  " + hidden));
        assertTrue(ran.toString(), ran.out.contains("      failed at step 3: an exception no one caught, in the UI"
                + " thread: java.lang.IllegalStateException (message hidden)\n"));
        assertFalse(ran.toString(), ran.out.contains("the list is gone"));
        assertTrue(ran.toString(), ran.out.endsWith("1 of 2 runs passed\n"));

        CliTest.Ran messages = CliTest.huella(CliTest.withApp(DEMO, "run", hidden.toString(),
                "--diagnostics=messages", "--json"));
        assertTrue(messages.toString(), messages.out.contains("java.lang.IllegalStateException: the list is gone"));
        assertTrue(messages.toString(), messages.out.contains("\"findings\":[{\"kind\":\"exception\""));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void anAgentAsksForDiagnosticsAndReadsFindingsAsFields() {
        AppProcess.Config c = new AppProcess.Config();
        c.app = DEMO;
        c.classpath = System.getProperty("huella.test.classpath");
        c.headless = true;
        Mcp mcp = new Mcp(c, new ByteArrayInputStream(new byte[0]), Main.utf8(new ByteArrayOutputStream()),
                Main.utf8(new ByteArrayOutputStream()));
        try {
            String answer = mcp.handle(Json.write(Json.object("jsonrpc", "2.0", "id", 1, "method", "tools/call",
                    "params", Json.object("name", "run_script", "arguments", Json.object("script", HIDDEN,
                            "diagnostics", true)))));
            Map<String, Object> result = (Map<String, Object>) ((Map<String, Object>) Json.parse(answer))
                    .get("result");
            List<Object> content = (List<Object>) result.get("content");
            String text = (String) ((Map<String, Object>) content.get(0)).get("text");
            String json = (String) ((Map<String, Object>) content.get(1)).get("text");
            System.out.println("MCP java " + System.getProperty("java.specification.version") + "\n" + text + json);
            assertTrue(text, text.startsWith("FAILED\n"));
            assertTrue(text, text.contains("the UI thread was blocked "));
            Map<String, Object> report = (Map<String, Object>) Json.parse(json);
            Map<String, Object> first = (Map<String, Object>) ((List<Object>) report.get("steps")).get(0);
            Map<String, Object> stall = (Map<String, Object>) ((List<Object>) first.get("findings")).get(0);
            assertEquals("stall", stall.get("kind"));
            assertEquals("app", stall.get("owner"));
            assertEquals(3L, report.get("failedAt"));
        } finally {
            mcp.handle(Json.write(Json.object("jsonrpc", "2.0", "id", 2, "method", "tools/call",
                    "params", Json.object("name", "stop_app", "arguments", Json.object()))));
        }
    }
}
