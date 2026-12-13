package co.vimagox.huella;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.JavaCode;
import co.vimagox.huella.format.ScriptFormat;
import javafx.event.Event;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseEvent;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.ByteArrayOutputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** A script in a test: loaded beside the test, played, checked; exported as test code; played by robot. */
public class BridgeTest {

    private DemoApp app;
    private Stage stage;

    private static <T> T fx(Callable<T> work) throws Exception {
        try {
            T t = WaitForAsyncUtils.asyncFx(work).get(30, TimeUnit.SECONDS);
            WaitForAsyncUtils.waitForFxEvents();
            return t;
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
        }
    }

    @Before
    public void show() throws Exception {
        FxToolkit.registerPrimaryStage();
        fx(() -> {
            app = new DemoApp();
            stage = new Stage();
            stage.setTitle("Huella demo");
            stage.setScene(new Scene(app.build(), 720, 560));
            stage.show();
            stage.toFront();
            return null;
        });
    }

    @After
    public void close() throws Exception {
        fx(() -> {
            stage.close();
            return null;
        });
        FxToolkit.cleanupStages();
    }

    private Node node(String target) throws Exception {
        return fx(() -> Targets.find(stage.getScene(), ScriptFormat.readTarget(target)).node());
    }

    @Test
    public void aScriptBesideTheTestPlaysAndPasses() throws Exception {
        Script script = ScriptFormat.read(BridgeTest.class, "save.huella");
        Player.play(script, stage).assertPassed();
        assertEquals("Saved Pears", fx(() -> app.status.getText()));
    }

    @Test
    public void aFailureIsAnAssertionErrorWithTheReport() {
        Script script = ScriptFormat.read("huella 1\npress button \"Sve\"\n");
        try {
            Player.play(script, stage, Player.options().timeout(200)).assertPassed();
            fail("it passed");
        } catch (AssertionError e) {
            assertTrue(e.getMessage(), e.getMessage().contains("failed at step 1: nothing is named button \"Sve\""));
        }
    }

    @Test
    public void exportedTestCodeBuildsTheSameScript() throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Assume.assumeTrue("a JDK with a compiler", compiler != null);
        Script script = ScriptFormat.read("huella 1\n"
                + "language \"en-GB\"\n"
                + "about name \"Weigh \\\"pears\\\" */ ok\"\n"
                + "var weight = \"12.5\"\n"
                + "\n"
                + "# by hand\n"
                + "set     \"Weight\" in \"Form\"  to \"${weight}\" commit enter\n"
                + "toggle  checkbox \"Fresh\"    off\n"
                + "choose  #tabs                  \"Data\"\n"
                + "choose  tree 1                 path \"Food › Fruit › Pears\"\n"
                + "select  table 1                rows \"Apples\" \"Leeks\"\n"
                + "slide   \"Amount\"             to 4.5\n"
                + "open    dialog \"Delete\"\n"
                + "close   dialog \"Delete\"\n"
                + "key     \"Shortcut+S\"\n"
                + "key     \"Esc\" on #name\n"
                + "wait    #save                  enabled within 2s\n"
                + "expect  #status                shows \"Saved \\\\ ok\"\n"
                + "expect  #a #b                  is checked\n"
                + "press   list 2\n");
        String code = JavaCode.junit4(script, "exported", "WeighTest");
        Path dir = Files.createTempDirectory("huella-export");
        Path source = dir.resolve("exported/WeighTest.java");
        Files.createDirectories(source.getParent());
        Files.write(source, code.getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        int result = compiler.run(null, null, errors, "-classpath", System.getProperty("java.class.path"),
                "-d", dir.toString(), source.toString());
        assertEquals(code + "\n" + errors, 0, result);
        try (URLClassLoader loader = new URLClassLoader(new URL[]{dir.toUri().toURL()},
                BridgeTest.class.getClassLoader())) {
            java.lang.reflect.Method m = loader.loadClass("exported.WeighTest").getDeclaredMethod("script");
            m.setAccessible(true);
            Script back = (Script) m.invoke(null);
            assertEquals(ScriptFormat.write(script), ScriptFormat.write(back));
            assertEquals(script, back);
        }
    }

    @Test
    public void byRobotTheRealKeysAndPointerAct() throws Exception {
        AtomicInteger typed = new AtomicInteger();
        AtomicInteger pressed = new AtomicInteger();
        Node name = node("#name");
        Node save = node("button \"Save\" in \"Form\"");
        fx(() -> {
            name.addEventFilter(KeyEvent.KEY_TYPED, (Event e) -> typed.incrementAndGet());
            save.addEventFilter(MouseEvent.MOUSE_PRESSED, (Event e) -> pressed.incrementAndGet());
            stage.getScene().getAccelerators().put(javafx.scene.input.KeyCombination.valueOf("Ctrl+Shift+K"),
                    () -> app.status.setText("Shortcut " + app.status.getText()));
            return null;
        });
        Report report = Player.play(ScriptFormat.read("huella 1\n"
                + "set #name to \"Pears Two\"\n"
                + "toggle checkbox \"Fresh\" on\n"
                + "press button \"Save\" in \"Form\"\n"
                + "expect #status shows \"Saved Pears Two\"\n"
                + "key \"Ctrl+Shift+K\"\n"
                + "expect #status shows \"Shortcut Saved Pears Two\"\n"), stage, Player.options().byRobot());
        assertTrue(report.toString(), report.passed());
        assertTrue(fx(() -> ((CheckBox) node("checkbox \"Fresh\"")).isSelected()));
        if (Player.robotAvailable()) {
            assertEquals("each letter typed", "Pears Two".length(), typed.get());
            assertEquals(1, pressed.get());
        } else {
            assertEquals("on JavaFX 8, by meaning", 0, typed.get() + pressed.get());
        }
    }

    @Test
    public void aTextTheRobotCannotTypeSaysSo() throws Exception {
        Assume.assumeTrue(Player.robotAvailable());
        Report report = Player.play(ScriptFormat.read("huella 1\nset #name to \"a@b\" by robot\n"), stage);
        assertFalse(report.passed());
        assertEquals("by robot types letters, digits, space and . , - only, not \"@\"; write by meaning on this step",
                report.reason());
        report = Player.play(ScriptFormat.read("huella 1\nset #name to \"a@b\"\n"), stage, Player.options().byRobot());
        assertTrue("a robot for the whole script types it by meaning", report.passed());
    }
}
