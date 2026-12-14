package co.vimagox.huella.attach;

import co.vimagox.huella.control.Attachments;
import co.vimagox.huella.cli.Main;
import org.junit.After;
import org.junit.Assume;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The agent jar as an app's JVM loads it, with -javaagent, in an app that knows nothing of Huella. */
public class JavaAgentTest {

    private Process app;
    private Path folder;
    private Path log;

    @After
    public void endTheApp() throws Exception {
        if (app != null) {
            app.destroy();
            app.waitFor(10, TimeUnit.SECONDS);
            app.destroyForcibly();
        }
    }

    private void start() throws Exception {
        Assume.assumeFalse("the agent needs JavaFX 9 or later", AgentTest.javafx8());
        folder = Files.createTempDirectory("huella-agent");
        log = folder.resolve("app.log");
        String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
        app = new ProcessBuilder(java, "-javaagent:" + System.getProperty("huella.test.agent") + "=control,folder="
                + folder, "-Djava.awt.headless=true", "-Dglass.platform=Monocle", "-Dmonocle.platform=Headless",
                "-Dprism.order=sw", "-Dprism.text=t2k", "-cp", System.getProperty("huella.test.classpath"),
                NoteApp.Main.class.getName())
                .redirectErrorStream(true).redirectOutput(log.toFile()).start();
        long end = System.currentTimeMillis() + 30_000;
        while (Attachments.list(folder).isEmpty()) {
            assertTrue("the app ended: " + read(log), app.isAlive());
            assertTrue("no control within 30 s: " + read(log), System.currentTimeMillis() < end);
            Thread.sleep(100);
        }
    }

    private static String read(Path file) throws Exception {
        return Files.exists(file) ? new String(Files.readAllBytes(file), StandardCharsets.UTF_8) : "";
    }

    @Test
    public void huellaAttachReachesTheRunningApp() throws Exception {
        start();
        String text = read(log);
        assertTrue(text, text.contains("shows the recording bar"));
        String[] out = AgentTest.huella("attached", "--attach-folder", folder.toString());
        assertTrue(out[1], out[1].matches("\\d+  " + NoteApp.Main.class.getName().replace("$", "\\$") + "\n"));

        Path script = folder.resolve("keep.huella");
        Files.write(script, "set #note to ${what}\npress button \"Keep\"\nexpect #status shows \"Kept ${what}\"\n"
                .getBytes(StandardCharsets.UTF_8));
        out = AgentTest.huella("run", script.toString(), "--var", "what=bread", "--attach", "--attach-folder",
                folder.toString());
        assertEquals(out[1], "0", out[0]);
        assertTrue(out[1], out[1].contains("1 of 1 run passed"));
        assertTrue("a client leaving does not end the app", app.isAlive());

        // an agent over MCP, attached: it reads the targets, and cannot restart the app
        String requests = String.join("\n", Arrays.asList(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\","
                        + "\"params\":{\"protocolVersion\":\"2025-06-18\"}}",
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"list_targets\"}}",
                "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\"start_app\"}}",
                "{\"jsonrpc\":\"2.0\",\"id\":4,\"method\":\"tools/call\",\"params\":{\"name\":\"stop_app\"}}")) + "\n";
        ByteArrayOutputStream mcpOut = new ByteArrayOutputStream();
        int code = Main.run(new String[]{"mcp", "--attach", "--attach-folder", folder.toString()},
                new ByteArrayInputStream(requests.getBytes(StandardCharsets.UTF_8)),
                Main.utf8(mcpOut), Main.utf8(new ByteArrayOutputStream()));
        assertEquals(0, code);
        List<String> lines = Arrays.asList(new String(mcpOut.toByteArray(), StandardCharsets.UTF_8).split("\n"));
        assertEquals(lines.toString(), 4, lines.size());
        assertTrue(lines.get(1), lines.get(1).contains("shows \\\"Kept bread\\\""));
        assertTrue(lines.get(2), lines.get(2).contains("\"isError\":true"));
        assertTrue(lines.get(2), lines.get(2).contains("cannot start it fresh"));
        assertTrue(lines.get(3), lines.get(3).contains("disconnected; the app keeps running"));
        assertTrue(app.isAlive());

        // the app's file goes when the app ends
        Path file = Attachments.list(folder).get(0).file;
        app.destroy();
        assertTrue(app.waitFor(10, TimeUnit.SECONDS));
        assertFalse(read(log), Files.exists(file));
    }
}
