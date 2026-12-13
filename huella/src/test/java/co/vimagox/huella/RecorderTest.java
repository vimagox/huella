package co.vimagox.huella;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.ScriptFormat;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Slider;
import javafx.scene.control.TableCell;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** A person's session on the demo app, through real input (the robot), records exactly the expected steps. */
public class RecorderTest {

    private final FxRobot robot = new FxRobot();
    private DemoApp app;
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
            if (recorder != null) {
                recorder.stop();
            }
            stage.close();
            return null;
        });
        FxToolkit.cleanupStages();
    }

    private void record(Recorder r) throws Exception {
        recorder = r;
        fx(() -> recorder.attach(stage));
    }

    private Node node(String target) throws Exception {
        return fx(() -> {
            Targets.Found found = Targets.find(stage.getScene(), ScriptFormat.readTarget(target));
            assertTrue(target + ": " + found.reason(), found.found());
            return found.node();
        });
    }

    private List<String> steps() throws Exception {
        return fx(() -> {
            List<String> lines = new ArrayList<>();
            for (Step s : recorder.script().steps()) {
                lines.add(s.toString());
            }
            return lines;
        });
    }

    @Test
    public void aSessionOnTheFormRecordsItsSteps() throws Exception {
        record(Recorder.create());
        robot.clickOn(node("#name")).write("Pears");
        robot.clickOn(node("\"Weight\"")).write("12.5");
        robot.clickOn(node("#password")).write("hunter2");
        robot.clickOn(node("checkbox \"Fresh\""));
        robot.clickOn(node("#food"));
        robot.clickOn((Node n) -> n instanceof ListCell && "Plums".equals(((ListCell<?>) n).getText()));
        Slider slider = (Slider) node("\"Amount\"");
        robot.drag(slider.lookup(".thumb")).moveBy(60, 0).drop();
        robot.clickOn(node("button \"Save\" in \"Form\""));
        robot.push(KeyCode.SHORTCUT, KeyCode.S);
        robot.clickOn("File").clickOn("Open…");

        String amount = fx(() -> new java.math.BigDecimal(slider.getValue())
                .setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString());
        assertEquals(Arrays.asList(
                "set #name to \"Pears\"",
                "set \"Weight\" to \"12.5\"",
                "set #password to ${secret1}",
                "toggle checkbox \"Fresh\" on",
                "choose #food \"Plums\"",
                "slide \"Amount\" to " + amount,
                "press button \"Save\" in \"Form\"",
                "key \"Shortcut+S\" on button \"Save\" in \"Form\"",
                "press menu \"File › Open…\""), steps());
        assertEquals("Opened", fx(() -> app.status.getText()));
        assertFalse("the password is nowhere", fx(() -> recorder.script().toString()).contains("hunter2"));
        assertTrue(fx(() -> recorder.warnings()).contains(
                "\"Weight\": by its label; an id would make it stable"));
    }

    @Test
    public void aSessionOnTheDataRecordsEachSelectionOnce() throws Exception {
        record(Recorder.create());
        robot.clickOn("Data");
        robot.clickOn((Node n) -> n instanceof ListCell && "Monday".equals(((ListCell<?>) n).getText()));
        robot.type(KeyCode.DOWN);
        robot.clickOn((Node n) -> n instanceof TableCell && "Leeks".equals(((TableCell<?, ?>) n).getText()));
        TreeView<?> tree = (TreeView<?>) node("tree 1 in \"Data\"");
        fx(() -> {
            tree.getRoot().getChildren().get(0).setExpanded(true);
            return null;
        });
        robot.clickOn((Node n) -> n instanceof TreeCell && "Pears".equals(((TreeCell<?>) n).getText()));
        robot.clickOn(node("button \"Save\" in \"Data\""));
        assertEquals(Arrays.asList(
                "choose #tabs \"Data\"",
                "choose list 1 in \"Data\" \"Tuesday\"",
                "select table 1 in \"Data\" rows \"Leeks\"",
                "choose tree 1 in \"Data\" path \"Food › Fruit › Pears\"",
                "press button \"Save\" in \"Data\""), steps());
    }

    @Test
    public void aDialogIsFollowed() throws Exception {
        Assume.assumeTrue("JavaFX 8 has no list of windows to follow", Recorder.followsNewWindows());
        record(Recorder.create());
        robot.clickOn(node("#delete"));
        robot.clickOn("OK");
        assertEquals(Arrays.asList(
                "press #delete",
                "open dialog \"Delete\"",
                "press button \"OK\" in \"Delete\""), steps());
        assertEquals("Deleted", fx(() -> app.status.getText()));

        // closed by its window's own button, which no event in the scene shows: the close is recorded
        robot.clickOn("Help").clickOn("About");
        fx(() -> {
            for (javafx.stage.Window w : robot.listWindows()) {
                if (w instanceof Stage && "About".equals(((Stage) w).getTitle())) {
                    ((Stage) w).close();
                }
            }
            return null;
        });
        List<String> all = steps();
        assertEquals(Arrays.asList(
                "press menu \"Help \u203A About\"",
                "open dialog \"About\"",
                "close dialog \"About\""), all.subList(3, all.size()));
    }

    @Test
    public void whatTheAppDoesInCodeIsNotRecorded() throws Exception {
        record(Recorder.create());
        robot.clickOn(node("#name")).write("A");
        @SuppressWarnings("unchecked")
        ComboBox<String> food = (ComboBox<String>) node("#food");
        TextField weight = (TextField) node("\"Weight\"");
        ListView<?> list = (ListView<?>) node("list 1 in \"Data\"");
        Slider amount = (Slider) node("\"Amount\"");
        fx(() -> {
            food.setValue("Pears");
            weight.setText("3");
            list.getSelectionModel().select(2);
            amount.setValue(9);
            return null;
        });
        robot.clickOn(node("#status"));
        assertEquals(Collections.singletonList("set #name to \"A\""), steps());
    }

    @Test
    public void hiddenTextIsKeptApart() throws Exception {
        record(Recorder.hidingText());
        robot.clickOn(node("#name")).write("Ana Pérez");
        robot.clickOn(node("#password")).write("hunter2");
        robot.clickOn(node("checkbox \"Fresh\""));
        assertEquals(Arrays.asList(
                "set #name to ${text1}",
                "set #password to ${secret1}",
                "toggle checkbox \"Fresh\" on"), steps());
        assertEquals(Collections.singletonMap("text1", "Ana Pérez"), fx(() -> recorder.hiddenValues()));
        assertTrue(fx(() -> recorder.script()).variables().isEmpty());
        assertEquals("Ana Pérez", fx(() -> recorder.script(Collections.singleton("text1"))).variables().get("text1"));
    }

    @Test
    public void aSensitiveNodeIsNeverRecorded() throws Exception {
        TextField card = new TextField();
        card.setId("card");
        javafx.scene.control.TabPane tabs = (javafx.scene.control.TabPane) node("#tabs");
        fx(() -> {
            VBox box = new VBox(card);
            box.getProperties().put(Recorder.SENSITIVE, true);
            ((VBox) tabs.getTabs().get(1).getContent()).getChildren().add(box);
            return null;
        });
        record(Recorder.create());
        robot.clickOn("Data");
        robot.clickOn(card).write("4111");
        robot.clickOn(node("button \"Save\" in \"Data\""));
        assertEquals(Arrays.asList(
                "choose #tabs \"Data\"",
                "set #card to ${secret1}",
                "press button \"Save\" in \"Data\""), steps());
    }

    @Test
    public void aKeyIsRecordedOnlyWhenNoControlTookIt() throws Exception {
        record(Recorder.create());
        robot.clickOn(node("#name")).write("Ab");
        robot.push(KeyCode.SHORTCUT, KeyCode.A);
        robot.push(KeyCode.F5);
        assertEquals(Arrays.asList(
                "set #name to \"Ab\"",
                "key \"F5\" on #name"), steps());
    }
}
