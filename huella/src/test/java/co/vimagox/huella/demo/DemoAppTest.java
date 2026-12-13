package co.vimagox.huella.demo;

import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuBar;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Slider;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeView;
import javafx.stage.Stage;
import org.junit.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** The demo app opens with every control the later phases record and replay. */
public class DemoAppTest {

    private static <T> T fx(Callable<T> work) throws Exception {
        FxToolkit.registerPrimaryStage();
        try {
            return WaitForAsyncUtils.asyncFx(work).get(30, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
        }
    }

    private static List<Node> all(Node node, List<Node> into) {
        into.add(node);
        if (node instanceof TabPane) {
            // every tab's content, shown or not; the skin's children would repeat the shown one
            ((TabPane) node).getTabs().forEach(t -> all(t.getContent(), into));
        } else if (node instanceof Parent) {
            ((Parent) node).getChildrenUnmodifiable().forEach(c -> all(c, into));
        }
        return into;
    }

    private static long count(List<Node> nodes, Class<?> type) {
        return nodes.stream().filter(type::isInstance).count();
    }

    @Test
    public void everyControlIsThere() throws Exception {
        fx(() -> {
            Stage stage = new Stage();
            DemoApp app = new DemoApp();
            stage.setScene(new Scene(app.build(), 720, 520));
            stage.show();
            List<Node> nodes = all(stage.getScene().getRoot(), new ArrayList<>());
            for (Class<?> type : new Class<?>[]{MenuBar.class, TextField.class, PasswordField.class, CheckBox.class,
                    ComboBox.class, Slider.class, ListView.class, TableView.class, TreeView.class}) {
                assertTrue(type.getSimpleName(), count(nodes, type) >= 1);
            }
            long saves = nodes.stream()
                    .filter(n -> n instanceof Button && "Save".equals(((Labeled) n).getText())).count();
            assertEquals("two Save buttons", 2, saves);
            assertTrue("some targets have ids", nodes.stream().anyMatch(n -> "name".equals(n.getId())));
            assertTrue("some have none", nodes.stream().anyMatch(n -> n instanceof TextField && n.getId() == null));
            stage.close();
            return null;
        });
    }

    @Test
    public void saveSaysWhatItSaved() throws Exception {
        fx(() -> {
            Stage stage = new Stage();
            DemoApp app = new DemoApp();
            stage.setScene(new Scene(app.build(), 720, 520));
            stage.show();
            List<Node> nodes = all(stage.getScene().getRoot(), new ArrayList<>());
            nodes.stream().filter(n -> "name".equals(n.getId())).findFirst().map(TextField.class::cast).get()
                    .setText("Pears");
            nodes.stream().filter(n -> n instanceof Button && "Save".equals(((Button) n).getText()))
                    .findFirst().map(Button.class::cast).get().fire();
            assertEquals("Saved Pears", app.status.getText());
            stage.close();
            return null;
        });
    }
}
