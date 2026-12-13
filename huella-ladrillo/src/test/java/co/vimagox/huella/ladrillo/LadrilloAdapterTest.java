package co.vimagox.huella.ladrillo;

import co.vimagox.huella.Player;
import co.vimagox.huella.Recorder;
import co.vimagox.huella.Report;
import co.vimagox.huella.Step;
import co.vimagox.huella.Targets;
import co.vimagox.huella.format.ScriptFormat;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ListCell;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Ladrillo's components named as one target each, recorded through real input, and played back by meaning. */
public class LadrilloAdapterTest {

    private final FxRobot robot = new FxRobot();
    private LadrilloScene app;
    private Stage stage;
    private Recorder recorder;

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
            app = new LadrilloScene();
            stage = new Stage();
            stage.setTitle("Ladrillo");
            stage.setScene(new Scene(app.build(), 900, 720));
            stage.show();
            stage.toFront();
            return null;
        });
    }

    @After
    public void close() throws Exception {
        fx(() -> {
            if (recorder != null) {
                recorder.stop();
            }
            stage.close();
            return null;
        });
        FxToolkit.cleanupStages();
    }

    private Node node(String target) throws Exception {
        return fx(() -> {
            Targets.Found found = Targets.find(stage.getScene(), ScriptFormat.readTarget(target));
            assertTrue(target + ": " + found.reason(), found.found());
            return found.node();
        });
    }

    private Report play(String script) {
        return Player.play(ScriptFormat.read(script), stage, Player.options().variable("secret1", "1234"));
    }

    private void record() throws Exception {
        recorder = Recorder.create();
        fx(() -> recorder.attach(stage));
    }

    private List<String> steps() throws Exception {
        WaitForAsyncUtils.waitForFxEvents();
        return fx(() -> {
            List<String> lines = new ArrayList<>();
            for (Step s : recorder.script().steps()) {
                lines.add(s.toString());
            }
            return lines;
        });
    }

    // ---------------------------------------------------------------- naming

    @Test
    public void aCompositeIsOneTargetNotItsParts() throws Exception {
        List<String> names = fx(() -> {
            List<String> all = new ArrayList<>();
            for (Targets.Name n : Targets.all(stage.getScene())) {
                all.add(n.target().toString());
            }
            return all;
        });
        assertTrue(names.toString(), names.containsAll(Arrays.asList(
                "#kind", "#browser", "#unit", "#crumbs", "#panel", "#count", "#pin", "#amount", "#fruit")));
        assertTrue("the panel's content is a target", names.contains("button \"Inside\""));
        assertTrue("the view shown is a target", names.contains("button \"Next\""));
        for (String n : names) {
            assertFalse("no part of a composite: " + n, n.startsWith("list ") || n.startsWith("link ")
                    || n.contains("\"kg\"") || n.contains("\"More\""));
        }
        assertEquals("#kind", fx(() -> Targets.name(app.kind).target().toString()));
        assertEquals("by its label without an id", "\"Kind\"", fx(() -> {
            app.kind.setId(null);
            return Targets.name(app.kind).target().toString();
        }));
    }

    // ---------------------------------------------------------------- replay

    @Test
    public void everyStepPlaysBackByMeaning() throws Exception {
        Report report = play("huella 1\n"
                + "choose #kind path \"Fruit › Pears\"\n"
                + "choose #browser path \"Vegetables › Leeks\" commit enter\n"
                + "expect #status shows \"chosen Leeks\"\n"
                + "choose #unit \"kg\"\n"
                + "choose #crumbs \"Food\"\n"
                + "expect #crumbs shows \"Home › Food\"\n"
                + "open #panel\n"
                + "press button \"Inside\"\n"
                + "close #panel\n"
                + "set #count to \"7\"\n"
                + "set #pin to ${secret1} commit enter\n"
                + "choose #fruit \"Plums\"\n");
        assertTrue(report.toString(), report.passed());
        assertEquals("Pears", fx(() -> app.kind.getValue()));
        assertEquals("Leeks", fx(() -> app.browser.getValue()));
        assertEquals("kg", fx(() -> app.unit.getValue()));
        assertEquals(Arrays.asList("Home", "Food"), fx(() -> new ArrayList<>(app.crumbs.getPath())));
        assertFalse(fx(() -> app.panel.isOpen()));
        assertEquals(7, (int) fx(() -> app.count.getValue()));
        assertEquals("1234", fx(() -> app.pin.getValue()));
        assertEquals("Plums", fx(() -> app.fruit.getValue()));
    }

    @Test
    public void anItemBehindAMenuSegmentIsChosen() throws Exception {
        Report report = play("huella 1\nchoose #unit \"oz\"\nexpect #unit shows \"oz\"\n");
        assertTrue(report.toString(), report.passed());
        assertEquals("oz", fx(() -> app.unit.getValue()));
    }

    @Test
    public void aCommitGoesToTheHandlerAndTheNextStepWaitsWhilePending() throws Exception {
        Report report = play("huella 1\n"
                + "set #amount to \"4\" commit enter\n"
                + "set #amount to \"6\" commit enter\n"
                + "expect #status shows \"saved 6\"\n");
        assertTrue(report.toString(), report.passed());
        assertEquals(Arrays.asList(4, 6), fx(() -> new ArrayList<>(app.committed)));
    }

    @Test
    public void aStepWaitsWhileTheViewsMove() throws Exception {
        Report report = play("huella 1\npress button \"Next\"\npress button \"Back\"\nexpect #status shows \"back\"\n");
        assertTrue(report.toString(), report.passed());
    }

    @Test
    public void aBrokenStepSaysWhatIsThere() throws Exception {
        Report report = play("huella 1\nchoose #kind path \"Fruit › Kiwis\"\n");
        assertFalse(report.passed());
        assertEquals("no \"Kiwis\" on the path \"Fruit › Kiwis\" in #kind; there: [Apples, Pears]", report.reason());

        report = play("huella 1\nchoose #crumbs \"Fruit\"\n");
        assertEquals("the step \"Fruit\" of #crumbs cannot be clicked", report.reason());

        report = play("huella 1\nset #count to \"twelve\"\n");
        assertFalse(report.passed());
        assertTrue(report.reason(), report.reason().startsWith("\"twelve\" is not a value of #count"));
    }

    // ---------------------------------------------------------------- recording

    @Test
    public void aSessionRecordsOneStepPerComponent() throws Exception {
        record();
        robot.clickOn(fx(() -> segment("kg")));
        robot.clickOn(fx(() -> crumb("Food")));
        robot.clickOn(app.toggle);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !app.panel.isMoving());
        robot.clickOn(app.toggle);
        WaitForAsyncUtils.waitFor(5, TimeUnit.SECONDS, () -> !app.panel.isMoving());
        robot.clickOn(app.fruit);
        robot.clickOn((Node n) -> n instanceof ListCell && "Pears".equals(((ListCell<?>) n).getText()));
        robot.clickOn(cell("Fruit"));
        robot.doubleClickOn(cell("Apples"));
        assertEquals(Arrays.asList(
                "choose #unit \"kg\"",
                "choose #crumbs \"Food\"",
                "open #panel",
                "close #panel",
                "choose #fruit \"Pears\"",
                "choose #browser path \"Fruit › Apples\" commit enter"), steps());
        assertEquals("chosen Apples", fx(() -> app.status.getText()));
    }

    @Test
    public void aPickInTheTreePickerIsAPath() throws Exception {
        record();
        robot.clickOn(app.kind);
        robot.write("Leeks");
        robot.type(KeyCode.ENTER);
        assertEquals("Leeks", fx(() -> app.kind.getValue()));
        assertEquals(Arrays.asList("choose #kind path \"Vegetables › Leeks\""), steps());
    }

    @Test
    public void typedValuesAreSetAndThePinIsASecret() throws Exception {
        record();
        robot.clickOn(app.count.getEditor());
        robot.push(KeyCode.SHORTCUT, KeyCode.A);
        robot.write("3");
        robot.type(KeyCode.ENTER);
        robot.clickOn(fx(() -> app.pin.lookup(".text-field")));
        robot.write("4321");
        robot.type(KeyCode.ENTER);
        assertEquals(Arrays.asList(
                "set #count to \"3\"",
                "set #pin to ${secret1} commit enter"), steps());
        assertFalse(fx(() -> recorder.script().toString()).contains("4321"));
        assertEquals("the recording replays", "3", fx(() -> String.valueOf(app.count.getValue())));
    }

    private Node segment(String word) {
        for (Node n : app.unit.lookupAll(".segment")) {
            if (word.equals(((ToggleButton) n).getText())) {
                return n;
            }
        }
        throw new AssertionError("no segment " + word);
    }

    private Node crumb(String word) {
        for (Node n : app.crumbs.lookupAll(".lad-breadcrumb-step")) {
            if (word.equals(((javafx.scene.control.Labeled) n).getText())) {
                return n;
            }
        }
        throw new AssertionError("no step " + word);
    }

    private static java.util.function.Predicate<Node> cell(String text) {
        return n -> n instanceof ListCell && text.equals(((ListCell<?>) n).getItem())
                && ((ListCell<?>) n).getListView().getStyleClass().contains("lad-column");
    }
}
