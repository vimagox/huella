package co.vimagox.huella.ui;

import co.vimagox.huella.Player;
import co.vimagox.huella.Report;
import co.vimagox.huella.Step;
import co.vimagox.huella.Table;
import co.vimagox.huella.Targets;
import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.ScriptFormat;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Labeled;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The recording bar beside the demo app: record, stop, play, save; a shortcut; never recorded or replayed itself. */
public class RecordingBarTest {

    private final FxRobot robot = new FxRobot();
    private DemoApp app;
    private Stage stage;
    private RecordingBar bar;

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
            stage.setX(0);
            stage.setY(0);
            stage.show();
            stage.toFront();
            return null;
        });
    }

    @After
    public void close() throws Exception {
        fx(() -> {
            if (bar != null) {
                bar.close();
            }
            stage.close();
            return null;
        });
        FxToolkit.cleanupStages();
    }

    private void openBar() throws Exception {
        bar = fx(() -> {
            RecordingBar b = RecordingBar.show(stage);
            b.window().setX(740);
            b.window().setY(0);
            return b;
        });
    }

    private Node node(String target) throws Exception {
        return fx(() -> Targets.find(stage.getScene(), ScriptFormat.readTarget(target)).node());
    }

    private Node button(String text) throws Exception {
        return fx(() -> {
            for (String kind : new String[]{".button", ".toggle-button"}) {
                for (Node n : bar.window().getScene().getRoot().lookupAll(kind)) {
                    if (n instanceof Labeled && text.equals(((Labeled) n).getText())) {
                        return n;
                    }
                }
            }
            throw new AssertionError("no " + text + " in the bar");
        });
    }

    private String status() throws Exception {
        return fx(() -> ((Labeled) ((javafx.scene.layout.BorderPane) bar.window().getScene().getRoot()).getBottom())
                .getText());
    }

    @Test
    public void recordStopAndPlayFromTheBar() throws Exception {
        openBar();
        robot.clickOn(button("Record"));
        robot.clickOn(node("checkbox \"Fresh\""));
        robot.clickOn(node("button \"Save\" in \"Form\""));
        robot.clickOn(button("Stop"));
        List<String> shown = fx(() -> {
            List<String> lines = new ArrayList<>();
            for (Step s : bar.script().steps()) {
                lines.add(s.toString());
            }
            return lines;
        });
        assertEquals(Arrays.asList("toggle checkbox \"Fresh\" on", "press button \"Save\" in \"Form\""), shown);

        fx(() -> {
            ((CheckBox) node("checkbox \"Fresh\"")).setSelected(false);
            app.status.setText("Ready");
            return null;
        });
        robot.clickOn(button("Play"));
        WaitForAsyncUtils.waitFor(10, TimeUnit.SECONDS, () -> status().startsWith("Played") || status().startsWith(
                "Failed"));
        assertEquals("Played: every step passed", status());
        assertTrue(fx(() -> ((CheckBox) node("checkbox \"Fresh\"")).isSelected()));
        assertEquals("Saved ", fx(() -> app.status.getText()));
    }

    @Test
    public void typedTextIsSavedApartAndReplaysFromItsTable() throws Exception {
        openBar();
        fx(() -> {
            bar.record();
            return null;
        });
        robot.clickOn(node("#name")).write("Ana, B.");
        robot.clickOn(node("button \"Save\" in \"Form\""));
        Path dir = Files.createTempDirectory("huella-bar");
        List<Path> files = fx(() -> {
            bar.stop();
            return bar.save(dir.resolve("bug.huella"));
        });
        assertEquals(Arrays.asList(dir.resolve("bug.huella"), dir.resolve("bug.values.csv")), files);
        String script = new String(Files.readAllBytes(files.get(0)), StandardCharsets.UTF_8);
        assertFalse("the typed text is not in the script", script.contains("Ana"));
        assertTrue(script, script.contains("set     #name"));
        assertTrue(script.contains("${text1}"));
        String values = new String(Files.readAllBytes(files.get(1)), StandardCharsets.UTF_8);
        assertEquals("text1\r\n\"Ana, B.\"\r\n", values);

        fx(() -> {
            app.status.setText("Ready");
            return null;
        });
        Report report = Player.playEach(ScriptFormat.read(files.get(0)), Table.csv(values), () -> stage,
                Player.options()).rows().get(0).report();
        assertTrue(report.toString(), report.passed());
        assertEquals("Saved Ana, B.", fx(() -> app.status.getText()));
    }

    @Test
    public void theShortcutShowsAndClosesTheBar() throws Exception {
        fx(() -> RecordingBar.installShortcut(stage, KeyCombination.valueOf("Shortcut+Shift+H")));
        robot.clickOn(node("#name"));
        robot.push(KeyCode.SHORTCUT, KeyCode.SHIFT, KeyCode.H);
        bar = fx(() -> RecordingBar.of(stage));
        assertTrue("the shortcut showed the bar", bar != null && fx(() -> bar.window().isShowing()));
        fx(() -> {
            bar.window().setX(740);
            return null;
        });
        robot.clickOn(node("#name"));
        robot.push(KeyCode.SHORTCUT, KeyCode.SHIFT, KeyCode.H);
        assertFalse(fx(() -> bar.window().isShowing()));
    }

    @Test
    public void theBarIsNeverATargetOfAReplay() throws Exception {
        openBar();
        Report report = Player.play(ScriptFormat.read("huella 1\npress button \"Clear\"\n"), stage,
                Player.options().timeout(300));
        assertFalse(report.passed());
        assertTrue(report.reason(), report.reason().startsWith("nothing is named button \"Clear\""));
    }
}
