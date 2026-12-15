package co.vimagox.huella.attach;

import co.vimagox.huella.control.Attachments;
import co.vimagox.huella.control.Session;
import co.vimagox.huella.Recorder;
import co.vimagox.huella.cli.Main;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.input.KeyCode;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintStream;
import java.io.Writer;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The agent in this JVM, as if loaded with -javaagent: the shortcut on new windows, and the control. */
public class AgentTest {

    private final FxRobot robot = new FxRobot();
    private final ByteArrayOutputStream log = new ByteArrayOutputStream();
    private Agent agent;
    private Stage stage;

    static boolean javafx8() {
        return System.getProperty("java.specification.version").startsWith("1.");
    }

    private static <T> T fx(Callable<T> work) throws Exception {
        try {
            T t = WaitForAsyncUtils.asyncFx(work).get(30, TimeUnit.SECONDS);
            WaitForAsyncUtils.waitForFxEvents();
            return t;
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
        }
    }

    private String log() {
        return new String(log.toByteArray(), StandardCharsets.UTF_8);
    }

    private PrintStream logStream() {
        return Main.utf8(log);
    }

    private static void until(String what, Callable<Boolean> condition) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        while (!condition.call()) {
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("waited for " + what);
            }
            Thread.sleep(50);
        }
    }

    @Before
    public void startJavaFX() throws Exception {
        FxToolkit.registerPrimaryStage();
    }

    @After
    public void stop() throws Exception {
        fx(() -> {
            if (agent != null) {
                agent.stop();
            }
            for (Window w : new java.util.ArrayList<>(Session.allWindows() == null
                    ? java.util.Collections.<Window>emptyList() : Session.allWindows())) {
                if (w instanceof Stage && w != FxToolkit.toolkitContext().getRegisteredStage()) {
                    ((Stage) w).close();
                }
            }
            return null;
        });
    }

    private void showNotes() throws Exception {
        stage = fx(() -> {
            Stage s = new Stage();
            s.setTitle("Notes");
            s.setScene(new Scene(NoteApp.content(), 300, 200));
            s.setX(0);
            s.setY(0);
            s.show();
            s.toFront();
            return s;
        });
    }

    private boolean barShowing() throws Exception {
        return fx(() -> {
            for (Window w : Session.allWindows()) {
                if (w.isShowing() && w.getScene() != null
                        && Boolean.TRUE.equals(w.getScene().getRoot().getProperties().get(Recorder.IGNORED))) {
                    return true;
                }
            }
            return false;
        });
    }

    @Test
    public void onJavaFX8ItSaysWhyItCannotWork() {
        Assume.assumeTrue(javafx8());
        assertNull(Agent.start("", logStream()));
        assertTrue(log(), log().contains("Huella needs JavaFX 9 or later here"));
    }

    @Test
    public void aWrongOptionIsNamed() {
        assertNull(Agent.start("control,colour=red", logStream()));
        assertTrue(log(), log().contains("no option colour"));
    }

    @Test
    public void theShortcutShowsTheBarInAWindowThatOpensLater() throws Exception {
        Assume.assumeFalse(javafx8());
        agent = Agent.start("shortcut=Shortcut+Shift+R", logStream());
        until("the agent to start", () -> log().contains("shows the recording bar"));
        showNotes();
        Node note = fx(() -> stage.getScene().lookup("#note"));
        robot.clickOn(note);
        robot.push(KeyCode.SHORTCUT, KeyCode.SHIFT, KeyCode.R);
        assertTrue("the shortcut showed the bar", barShowing());
        // and the bar's own window gets no shortcut of its own: the same keys close it
        robot.push(KeyCode.SHORTCUT, KeyCode.SHIFT, KeyCode.R);
        assertFalse(barShowing());
    }

    @Test
    public void theControlRunsScriptsFromHuellaAttach() throws Exception {
        Assume.assumeFalse(javafx8());
        Path folder = Files.createTempDirectory("huella-attach");
        showNotes();
        agent = Agent.start("bar=off,control,folder=" + folder, logStream());
        until("the control to open", () -> agent.control() != null);
        List<Attachments.Entry> entries = Attachments.list(folder);
        assertEquals(1, entries.size());
        if (!System.getProperty("os.name").toLowerCase(java.util.Locale.ROOT).contains("win")) {
            assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(
                    Files.getPosixFilePermissions(entries.get(0).file)));
        }

        String[] out = huella("targets", "--attach", "--attach-folder", folder.toString());
        assertEquals(out[1], "0", out[0]);
        assertTrue(out[1], out[1].contains("window \"Notes\""));
        assertTrue(out[1], out[1].contains("#note"));

        Path script = folder.resolve("keep.huella");
        Files.write(script, "set #note to \"milk\"\npress button \"Keep\"\nexpect #status shows \"Kept milk\"\n"
                .getBytes(StandardCharsets.UTF_8));
        out = huella("run", script.toString(), "--attach", entries.get(0).pid, "--attach-folder", folder.toString());
        assertEquals(out[1], "0", out[0]);
        // the app was not started fresh: it shows what the script did
        assertEquals("Kept milk", fx(() -> ((javafx.scene.control.Label) stage.getScene().lookup("#status"))
                .getText()));

        // a client without the token gets nothing
        try (Socket s = new Socket(InetAddress.getLoopbackAddress(), entries.get(0).port)) {
            Writer w = new OutputStreamWriter(s.getOutputStream(), StandardCharsets.UTF_8);
            w.write("not the token\n{\"op\":\"targets\"}\n");
            w.flush();
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            assertEquals("{\"ready\":false,\"error\":\"not the token of this app\"}", r.readLine());
            assertNull(r.readLine());
        }

        fx(() -> {
            agent.stop();
            return null;
        });
        assertFalse("stopping removes the file", Files.exists(entries.get(0).file));
        agent = null;
    }

    @Test
    public void withDiagnosticsEveryRunNotesWhatNoOneSees() throws Exception {
        Assume.assumeFalse(javafx8());
        Path folder = Files.createTempDirectory("huella-attach");
        // the demo's exceptions are expected here: TestFX's own handler is told of them too
        WaitForAsyncUtils.autoCheckException = false;
        try {
            stage = fx(() -> {
                Stage s = new Stage();
                s.setTitle("Huella demo");
                s.setScene(new Scene(new co.vimagox.huella.demo.DemoApp().build(), 720, 560));
                s.show();
                return s;
            });
            agent = Agent.start("bar=off,control,diagnostics,folder=" + folder, logStream());
            until("the control to open", () -> agent.control() != null);
            assertTrue(log(), log().contains("huella-attach: diagnostics on"));
            Path script = folder.resolve("refresh.huella");
            Files.write(script, "press menu \"Tools › Refresh\"\n".getBytes(StandardCharsets.UTF_8));
            String[] out = huella("run", script.toString(), "--attach", "--attach-folder", folder.toString());
            assertEquals(out[1], "1", out[0]);
            assertTrue(out[1], out[1].contains("failed at step 1: an exception no one caught, in the UI thread:"
                    + " java.lang.IllegalStateException (message hidden)"));
        } finally {
            WaitForAsyncUtils.clearExceptions();
            WaitForAsyncUtils.autoCheckException = true;
        }
    }

    @Test
    public void aWrongDiagnosticsValueIsNamed() {
        assertNull(Agent.start("diagnostics=loud", logStream()));
        assertTrue(log(), log().contains("diagnostics takes nothing, on, off or messages: loud"));
    }

    /** Runs the command line in this JVM: its exit code and what it printed. */
    static String[] huella(String... args) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int code = Main.run(args, new ByteArrayInputStream(new byte[0]), Main.utf8(out), Main.utf8(err));
        return new String[]{String.valueOf(code), new String(out.toByteArray(), StandardCharsets.UTF_8)
                + new String(err.toByteArray(), StandardCharsets.UTF_8)};
    }
}
