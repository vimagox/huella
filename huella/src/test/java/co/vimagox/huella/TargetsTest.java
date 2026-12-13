package co.vimagox.huella;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.ScriptFormat;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Labeled;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class TargetsTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private Stage stage;

    private static <T> T fx(Callable<T> work) throws Exception {
        FxToolkit.registerPrimaryStage();
        try {
            return WaitForAsyncUtils.asyncFx(work).get(30, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
        }
    }

    private Scene show(javafx.scene.Parent root) {
        stage = new Stage();
        stage.setTitle("Huella demo");
        Scene scene = new Scene(root, 720, 520);
        stage.setScene(scene);
        stage.show();
        return scene;
    }

    @After
    public void close() throws Exception {
        if (stage != null) {
            fx(() -> {
                stage.close();
                return null;
            });
        }
    }

    // Each target with the name it gets.
    private static Map<Node, Targets.Name> names(Scene scene) {
        Map<Node, Targets.Name> names = new IdentityHashMap<>();
        for (SceneIndex.Entry e : new SceneIndex(scene).entries) {
            names.put(e.node, Targets.name(e.node));
        }
        return names;
    }

    private static Node node(Scene scene, String target) {
        Targets.Found found = Targets.find(scene, ScriptFormat.readTarget(target));
        assertTrue(target + ": " + found.reason(), found.found());
        return found.node();
    }

    @Test
    public void eachTargetOfTheDemoIsNamedAndFoundAgain() throws Exception {
        fx(() -> {
            Scene scene = show(new DemoApp().build());
            Map<Node, Targets.Name> names = names(scene);
            assertTrue(names.size() > 15);
            for (Map.Entry<Node, Targets.Name> e : names.entrySet()) {
                Targets.Found found = Targets.find(scene, e.getValue().target());
                assertSame(e.getValue() + ": " + found.reason(), e.getKey(), found.node());
            }
            return null;
        });
    }

    @Test
    public void eachControlGetsTheMostStableName() throws Exception {
        fx(() -> {
            Scene scene = show(new DemoApp().build());
            Map<String, String> expected = new HashMap<>();
            expected.put("#name", "STABLE");
            expected.put("#password", "STABLE");
            expected.put("#food", "STABLE");
            expected.put("#delete", "STABLE");
            expected.put("#status", "STABLE");
            expected.put("#tabs", "STABLE");
            expected.put("\"Weight\"", "LANGUAGE");
            expected.put("\"Amount\"", "LANGUAGE");
            expected.put("checkbox \"Fresh\"", "LANGUAGE");
            expected.put("button \"Save\" in \"Form\"", "LANGUAGE");
            expected.put("button \"Save\" in \"Data\"", "LANGUAGE");
            expected.put("label \"Weight\"", "LANGUAGE");
            expected.put("list 1 in \"Data\"", "FRAGILE");
            expected.put("table 1 in \"Data\"", "FRAGILE");
            expected.put("tree 1 in \"Data\"", "FRAGILE");
            expected.put("menubar 1", "FRAGILE");
            Map<String, String> actual = new HashMap<>();
            for (Targets.Name n : Targets.all(scene)) {
                actual.put(n.target().toString(), n.stability().name());
            }
            for (Map.Entry<String, String> e : expected.entrySet()) {
                assertEquals(e.getKey() + " in " + actual, e.getValue(), actual.get(e.getKey()));
            }
            return null;
        });
    }

    @Test
    public void twoSaveButtonsAreToldApart() throws Exception {
        fx(() -> {
            DemoApp app = new DemoApp();
            Scene scene = show(app.build());
            Node form = node(scene, "button \"Save\" in \"Form\"");
            Node data = node(scene, "button \"Save\" in \"Data\"");
            assertFalse(form == data);
            ((Button) form).fire();
            assertTrue(app.status.getText().startsWith("Saved "));
            ((Button) data).fire();
            assertEquals("Saved data", app.status.getText());

            Targets.Found both = Targets.find(scene, ScriptFormat.readTarget("button \"Save\""));
            assertFalse(both.found());
            assertNull(both.node());
            assertEquals(2, both.matches().size());
            assertTrue(both.reason(), both.reason().startsWith("2 nodes are named button \"Save\""));
            return null;
        });
    }

    @Test
    public void namesSurviveAResizeAndANewTheme() throws Exception {
        File css = folder.newFile("theme.css");
        Files.write(css.toPath(), (".root { -fx-font-size: 20px; -fx-padding: 30; }\n"
                + ".button { -fx-padding: 12 40 12 40; }\n").getBytes(StandardCharsets.UTF_8));
        Map<Node, Targets.Name> before = fx(() -> names(show(new DemoApp().build())));
        fx(() -> {
            stage.setWidth(400);
            stage.setHeight(900);
            stage.getScene().getStylesheets().add(css.toURI().toString());
            stage.getScene().getRoot().applyCss();
            stage.getScene().getRoot().layout();
            return null;
        });
        WaitForAsyncUtils.waitForFxEvents();
        fx(() -> {
            for (Map.Entry<Node, Targets.Name> e : before.entrySet()) {
                assertSame(e.getValue().toString(), e.getKey(),
                        Targets.find(stage.getScene(), e.getValue().target()).node());
            }
            return null;
        });
    }

    @Test
    public void anIdSurvivesAChangeOfLanguage() throws Exception {
        fx(() -> {
            Scene scene = show(new DemoApp().build());
            Node name = node(scene, "#name");
            Node weight = node(scene, "\"Weight\"");
            Map<String, String> spanish = new HashMap<>();
            spanish.put("Name", "Nombre");
            spanish.put("Weight", "Peso");
            spanish.put("Save", "Guardar");
            spanish.put("Form", "Formulario");
            spanish.put("Data", "Datos");
            for (SceneIndex.Entry e : new SceneIndex(scene).entries) {
                if (e.node instanceof Labeled && spanish.containsKey(((Labeled) e.node).getText())) {
                    ((Labeled) e.node).setText(spanish.get(((Labeled) e.node).getText()));
                }
                if (e.node instanceof TabPane) {
                    for (Tab tab : ((TabPane) e.node).getTabs()) {
                        tab.setText(spanish.get(tab.getText()));
                    }
                }
            }
            assertSame(name, node(scene, "#name"));
            Targets.Found english = Targets.find(scene, ScriptFormat.readTarget("\"Weight\""));
            assertFalse(english.found());
            assertTrue(english.reason(), english.reason().startsWith("nothing is named \"Weight\""));
            assertSame(weight, node(scene, "\"Peso\""));
            assertEquals(Targets.Stability.LANGUAGE, Targets.name(weight).stability());
            assertTrue(Targets.name(weight).why(), Targets.name(weight).why().contains("an id would make it stable"));
            return null;
        });
    }

    @Test
    public void anIdUsedTwiceIsNamedWithItsParentsIds() throws Exception {
        fx(() -> {
            TextField first = new TextField();
            first.setId("amount");
            TextField second = new TextField();
            second.setId("amount");
            VBox left = new VBox(new HBox(first));
            left.setId("left");
            VBox right = new VBox(second);
            right.setId("right");
            Scene scene = show(new HBox(left, right));
            assertEquals("#left #amount", Targets.name(first).target().toString());
            assertEquals("#right #amount", Targets.name(second).target().toString());
            assertEquals(Targets.Stability.STABLE, Targets.name(second).stability());
            assertSame(second, node(scene, "#right #amount"));
            assertEquals(2, Targets.find(scene, Target.id("amount")).matches().size());
            return null;
        });
    }

    @Test
    public void aMissingTargetNamesTheCloseOnes() throws Exception {
        fx(() -> {
            Scene scene = show(new DemoApp().build());
            Targets.Found found = Targets.find(scene, ScriptFormat.readTarget("button \"Sve\" in \"Form\""));
            assertFalse(found.found());
            assertEquals("button \"Save\" in \"Form\"", found.close().get(0).toString());
            assertTrue(found.reason(), found.reason().contains("close: button \"Save\" in \"Form\""));
            found = Targets.find(scene, Target.id("nme"));
            assertEquals("#name", found.close().get(0).toString());
            return null;
        });
    }

    @Test
    public void thePartsOfASkinAreNotTargets() throws Exception {
        fx(() -> {
            Scene scene = show(new DemoApp().build());
            scene.getRoot().applyCss();
            scene.getRoot().layout();
            List<String> roles = new ArrayList<>();
            for (Targets.Name n : Targets.all(scene)) {
                roles.add(n.target().role() == null ? "" : n.target().role());
            }
            for (String part : new String[]{"scrollbar", "listitem", "tablecell", "treeitem", "text"}) {
                assertFalse(part + " in " + roles, roles.contains(part));
            }
            Node inner = ((TextField) node(scene, "#name")).getChildrenUnmodifiable().get(0);
            try {
                Targets.name(inner);
                fail("a part of a skin was named");
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage(), e.getMessage().startsWith("not a target"));
            }
            return null;
        });
    }
}
