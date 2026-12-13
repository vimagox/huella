package co.vimagox.huella;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.ScriptFormat;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.Slider;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeView;
import javafx.scene.input.KeyCode;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.After;
import org.junit.Assume;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class PlayerTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FxRobot robot = new FxRobot();
    private final List<Stage> stages = new ArrayList<>();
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

    // A fresh demo app in its own window, which becomes the one under test.
    private void show() throws Exception {
        FxToolkit.registerPrimaryStage();
        fx(() -> {
            app = new DemoApp();
            stage = new Stage();
            stage.setTitle("Huella demo");
            stage.setScene(new Scene(app.build(), 720, 560));
            stage.show();
            stage.toFront();
            stages.add(stage);
            return null;
        });
    }

    @After
    public void close() throws Exception {
        fx(() -> {
            for (Stage s : stages) {
                s.close();
            }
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

    private Report play(String script, Player.Options options) {
        return Player.play(ScriptFormat.read(script), stage, options);
    }

    private Report play(String script) {
        return play(script, Player.options());
    }

    // What a person sees of the demo app.
    private Map<String, String> state() throws Exception {
        TextField name = (TextField) node("#name");
        TextField weight = (TextField) node("\"Weight\"");
        TextField password = (TextField) node("#password");
        CheckBox fresh = (CheckBox) node("checkbox \"Fresh\"");
        ComboBox<?> food = (ComboBox<?>) node("#food");
        Slider amount = (Slider) node("\"Amount\"");
        TabPane tabs = (TabPane) node("#tabs");
        ListView<?> list = (ListView<?>) node("list 1 in \"Data\"");
        TableView<?> table = (TableView<?>) node("table 1 in \"Data\"");
        TreeView<?> tree = (TreeView<?>) node("tree 1 in \"Data\"");
        return fx(() -> {
            Map<String, String> s = new LinkedHashMap<>();
            s.put("name", name.getText());
            s.put("weight", weight.getText());
            s.put("password", password.getText());
            s.put("fresh", String.valueOf(fresh.isSelected()));
            s.put("food", String.valueOf(food.getValue()));
            s.put("amount", String.format(java.util.Locale.ROOT, "%.2f", amount.getValue()));
            s.put("tab", tabs.getSelectionModel().getSelectedItem().getText());
            s.put("list", String.valueOf(list.getSelectionModel().getSelectedItem()));
            s.put("table", String.valueOf(table.getSelectionModel().getSelectedIndices()));
            s.put("tree", tree.getSelectionModel().getSelectedItem() == null ? "null"
                    : String.valueOf(tree.getSelectionModel().getSelectedItem().getValue()));
            s.put("status", app.status.getText());
            return s;
        });
    }

    private Script record(Runnable session) throws Exception {
        Recorder recorder = Recorder.create();
        fx(() -> recorder.attach(stage));
        session.run();
        return fx(() -> {
            Script s = recorder.script();
            recorder.stop();
            return s;
        });
    }

    @Test
    public void aRecordedSessionOnTheFormReplaysToTheSameState() throws Exception {
        show();
        Node name = node("#name");
        Node weight = node("\"Weight\"");
        Node password = node("#password");
        Node fresh = node("checkbox \"Fresh\"");
        Node food = node("#food");
        Slider amount = (Slider) node("\"Amount\"");
        Node save = node("button \"Save\" in \"Form\"");
        Script script = record(() -> {
            robot.clickOn(name).write("Pears");
            robot.clickOn(weight).write("12.5").type(KeyCode.ENTER);
            robot.clickOn(password).write("hunter2");
            robot.clickOn(fresh);
            robot.clickOn(food);
            robot.clickOn((Node n) -> n instanceof ListCell && "Plums".equals(((ListCell<?>) n).getText()));
            robot.drag(amount.lookup(".thumb")).moveBy(60, 0).drop();
            robot.clickOn(save);
            robot.clickOn("File").clickOn("Open…");
        });
        assertTrue(script.toString(), script.toString().contains("to \"12.5\" commit enter"));
        Map<String, String> recorded = state();

        show();
        Report report = play(script.toString(), Player.options().variable("secret1", "hunter2"));
        assertTrue(report.toString(), report.passed());
        assertEquals(recorded, state());
    }

    @Test
    public void aRecordedSessionOnTheDataReplaysToTheSameState() throws Exception {
        show();
        TreeView<?> tree = (TreeView<?>) node("tree 1 in \"Data\"");
        Node save = node("button \"Save\" in \"Data\"");
        Script script = record(() -> {
            robot.clickOn("Data");
            robot.clickOn((Node n) -> n instanceof ListCell && "Monday".equals(((ListCell<?>) n).getText()));
            robot.type(KeyCode.DOWN);
            robot.clickOn((Node n) -> n instanceof TableCell && "Leeks".equals(((TableCell<?, ?>) n).getText()));
            try {
                fx(() -> {
                    tree.getRoot().getChildren().get(0).setExpanded(true);
                    return null;
                });
            } catch (Exception e) {
                throw new AssertionError(e);
            }
            robot.clickOn((Node n) -> n instanceof TreeCell && "Pears".equals(((TreeCell<?>) n).getText()));
            robot.clickOn(save);
        });
        Map<String, String> recorded = state();

        show();
        Report report = play(script.toString());
        assertTrue(report.toString(), report.passed());
        assertEquals(recorded, state());
    }

    @Test
    public void everyStepKindPlays() throws Exception {
        show();
        Report report = play("var food = \"Pears\"\n"
                + "set #name to \"Ana\"\n"
                + "set \"Weight\" to \"3\"\n"
                + "toggle checkbox \"Fresh\" on\n"
                + "toggle checkbox \"Fresh\" off\n"
                + "toggle checkbox \"Fresh\" on\n"
                + "choose #food ${food}\n"
                + "slide \"Amount\" to 7.5\n"
                + "expect \"Amount\" shows \"7.5\"\n"
                + "expect \"Fresh\" is checked\n"
                + "key \"Shortcut+S\" on #name\n"
                + "press button \"Save\" in \"Form\"\n"
                + "wait #status visible\n"
                + "expect #status shows \"Saved Ana\"\n"
                + "press menu \"File › Open…\"\n"
                + "expect #status shows \"Opened\"\n"
                + "choose #tabs \"Data\"\n"
                + "choose list 1 in \"Data\" \"Wednesday\"\n"
                + "select table 1 in \"Data\" rows \"Pears\"\n"
                + "choose tree 1 in \"Data\" path \"Food › Vegetables › Leeks\"\n"
                + "expect tree 1 in \"Data\" shows \"Leeks\"\n"
                + "select table 1 in \"Data\" none\n"
                + "wait #delete hidden\n");
        assertTrue(report.toString(), report.passed());
        Map<String, String> s = state();
        assertEquals("Ana", s.get("name"));
        assertEquals("true", s.get("fresh"));
        assertEquals("Pears", s.get("food"));
        assertEquals("7.50", s.get("amount"));
        assertEquals("Data", s.get("tab"));
        assertEquals("Wednesday", s.get("list"));
        assertEquals("[]", s.get("table"));
        assertEquals("Leeks", s.get("tree"));
    }

    @Test
    public void aDialogOpensAndCloses() throws Exception {
        Assume.assumeTrue("JavaFX 8 has no list of windows", Recorder.followsNewWindows());
        show();
        Report report = play("press #delete\n"
                + "open dialog \"Delete\"\n"
                + "press button \"OK\" in \"Delete\"\n"
                + "expect #status shows \"Deleted\"\n"
                + "press menu \"Help › About\"\n"
                + "open dialog \"About\"\n"
                + "close dialog \"About\"\n"
                + "wait button \"Close\" in \"About\" hidden\n");
        assertTrue(report.toString(), report.passed());
    }

    @Test
    public void enterCommitsLikeThePersonDid() throws Exception {
        show();
        TextField name = (TextField) node("#name");
        Button save = (Button) node("button \"Save\" in \"Form\"");
        List<String> actions = new ArrayList<>();
        fx(() -> {
            name.setOnAction(e -> actions.add("enter " + name.getText()));
            save.setDefaultButton(true);
            save.setOnAction(e -> actions.add("save"));
            return null;
        });
        assertTrue(play("set #name to \"A\"\nset #name to \"B\" commit enter\n").passed());
        assertEquals("the field's action, not the default button", Arrays.asList("enter B"), actions);
    }

    @Test
    public void aMissingTargetFailsWithTheNamesThatCameClose() throws Exception {
        show();
        Report report = play("set #name to \"A\"\npress button \"Sve\" in \"Form\"\npress #delete\n",
                Player.options().timeout(300));
        assertFalse(report.passed());
        assertEquals(2, report.failure().index());
        assertEquals("nothing is named button \"Sve\" in \"Form\"; close: button \"Save\" in \"Form\", "
                + "button \"Save\" in \"Data\"", report.reason());
        assertEquals(Arrays.asList(Report.Status.PASSED, Report.Status.FAILED, Report.Status.NOT_RUN),
                statuses(report));
        assertTrue(report.toString(), report.toString().contains("failed at step 2: nothing is named"));
        assertTrue(report.toJson(), report.toJson().startsWith("{\"passed\":false,\"failedAt\":2,"
                + "\"step\":\"press button \\\"Sve\\\" in \\\"Form\\\"\",\"reason\":\"nothing is named"));
        assertNotNull(report.picture());
        File png = folder.newFile("failure.png");
        assertTrue(report.writePicture(png.toPath()));
        byte[] head = Arrays.copyOf(Files.readAllBytes(png.toPath()), 8);
        assertArrayEquals(new byte[]{(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'}, head);
    }

    @Test
    public void aBrokenStepFailsWithAClearReason() throws Exception {
        show();
        Node delete = node("#delete");
        fx(() -> {
            delete.setDisable(true);
            return null;
        });
        Player.Options quick = Player.options().timeout(300);
        assertEquals("#delete is not enabled", play("press #delete\n", quick).reason());
        assertEquals("expected #status to show \"Saved\", it shows \"Ready\"",
                play("expect #status shows \"Saved\"\n", quick).reason());
        assertEquals("no item \"Kiwis\" in #food; items: [Apples, Pears, Plums]",
                play("choose #food \"Kiwis\"\n", quick).reason());
        assertEquals("no value for the variable secret1: a secret is never recorded, give it to the player",
                play("set #password to ${secret1}\n", quick).reason());
        assertEquals("#status cannot be pressed: it is a label", play("press #status\n", quick).reason());
        assertEquals("\"Fresh\" is not checked", play("expect \"Fresh\" is checked\n", quick).reason());
        assertEquals("#tabs is not hidden", play("wait #tabs hidden within 200ms\n").reason());
    }

    @Test
    public void aStepWaitsForItsTarget() throws Exception {
        show();
        Node delete = node("#delete");
        fx(() -> {
            delete.setDisable(true);
            delete.pseudoClassStateChanged(Player.PENDING, true);
            return null;
        });
        new Thread(() -> {
            try {
                Thread.sleep(300);
                fx(() -> {
                    delete.setDisable(false);
                    return null;
                });
                Thread.sleep(300);
                fx(() -> {
                    delete.pseudoClassStateChanged(Player.PENDING, false);
                    return null;
                });
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }).start();
        Report report = play("press #delete\n");
        assertTrue(report.toString(), report.passed());
        assertTrue("it waited", report.results().get(0).millis() >= 500);
        if (Recorder.followsNewWindows()) {
            assertTrue(play("press button \"OK\" in \"Delete\"\n").passed());
        }
    }

    @Test
    public void pacedReplayHighlightsAndCleansUp() throws Exception {
        show();
        Report report = play("set #name to \"A\"\ntoggle checkbox \"Fresh\" on\n", Player.options().paced(150));
        assertTrue(report.toString(), report.passed());
        assertTrue(report.results().get(0).millis() >= 150);
        if (Recorder.followsNewWindows()) {
            List<Window> windows = fx(() -> new ArrayList<>(Windows.all()));
            for (Window w : windows) {
                assertFalse("a highlight left showing", w instanceof PopupWindow && w.isShowing());
            }
        }
    }

    @Test
    public void playIsNotForTheUiThread() throws Exception {
        show();
        try {
            fx(() -> Player.play(Script.builder().build(), stage));
            fail();
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("use start"));
        }
    }

    private static List<Report.Status> statuses(Report report) {
        List<Report.Status> s = new ArrayList<>();
        for (Report.Result r : report.results()) {
            s.add(r.status());
        }
        return s;
    }
}
