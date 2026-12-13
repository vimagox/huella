package co.vimagox.huella.ladrillo;

import co.vimagox.ladrillo.field.LadComboBox;
import co.vimagox.ladrillo.field.LadPasswordField;
import co.vimagox.ladrillo.field.LadSegmentedControl;
import co.vimagox.ladrillo.field.LadSpinner;
import co.vimagox.ladrillo.field.LadTextField;
import co.vimagox.ladrillo.field.LadTreePicker;
import co.vimagox.ladrillo.nav.LadBreadcrumb;
import co.vimagox.ladrillo.nav.LadViewStack;
import co.vimagox.ladrillo.pane.LadSidebar;
import co.vimagox.ladrillo.pane.LadSidebarToggle;
import co.vimagox.ladrillo.tree.LadColumnBrowser;
import co.vimagox.ladrillo.tree.TreeSource;
import javafx.animation.PauseTransition;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** One window with the Ladrillo components Huella has steps for. */
final class LadrilloScene {

    static final Map<String, List<String>> TREE = new HashMap<>();

    static {
        TREE.put("", Arrays.asList("Fruit", "Vegetables"));
        TREE.put("Fruit", Arrays.asList("Apples", "Pears"));
        TREE.put("Vegetables", Collections.singletonList("Leeks"));
    }

    final LadTreePicker<String> kind = new LadTreePicker<>(tree());
    final LadColumnBrowser<String> browser = new LadColumnBrowser<>(tree());
    final LadSegmentedControl<String> unit = LadSegmentedControl.of("g", "g", "kg");
    final LadBreadcrumb<String> crumbs = new LadBreadcrumb<>("Home", "Food", "Fruit");
    final LadSidebar panel = new LadSidebar(new VBox(new Button("Inside")));
    final LadSidebarToggle toggle = new LadSidebarToggle(panel);
    final LadSpinner<Integer> count = LadSpinner.forInteger(0, 10);
    final LadPasswordField pin = new LadPasswordField();
    final LadTextField<Integer> amount = LadTextField.forInteger();
    final LadComboBox<String> fruit = LadComboBox.of("Apples", "Apples", "Pears", "Plums");
    final LadViewStack stack = new LadViewStack();
    final Label status = new Label();
    /** What the amount's commit handler was given, in order. */
    final List<Integer> committed = new ArrayList<>();

    static TreeSource<String> tree() {
        return TreeSource.of("", (String s) -> TREE.getOrDefault(s, Collections.<String>emptyList()))
                .withLeaf(s -> !TREE.containsKey(s));
    }

    Parent build() {
        kind.setId("kind");
        kind.setLabel("Kind");
        browser.setId("browser");
        browser.setPrefHeight(140);
        browser.setOnChosen(item -> status.setText("chosen " + item));
        unit.setId("unit");
        unit.addMenu("More", Arrays.asList("lb", "oz"));
        crumbs.setId("crumbs");
        crumbs.setOnStep(item -> {
            List<String> now = new ArrayList<>(crumbs.getPath());
            crumbs.getPath().setAll(now.subList(0, now.indexOf(item) + 1));
            status.setText("went to " + item);
        });
        panel.setId("panel");
        panel.setOpenImmediately(false);
        toggle.setId("toggle");
        count.setId("count");
        pin.setId("pin");
        amount.setId("amount");
        // a slow answer, as a submission's: pending meanwhile
        amount.setCommitHandler(v -> {
            committed.add(v);
            amount.setPending(true);
            PauseTransition answer = new PauseTransition(Duration.millis(300));
            answer.setOnFinished(e -> {
                amount.setValue(v);
                amount.setPending(false);
                status.setText("saved " + v);
            });
            answer.play();
            return true;
        });
        fruit.setId("fruit");
        stack.setId("stack");
        Button next = new Button("Next");
        Button back = new Button("Back");
        VBox first = new VBox(new Label("First"), next);
        VBox second = new VBox(new Label("Second"), back);
        next.setOnAction(e -> stack.show(second, LadViewStack.Direction.FORWARD));
        back.setOnAction(e -> {
            stack.show(first, LadViewStack.Direction.BACKWARD);
            status.setText("back");
        });
        stack.show(first, LadViewStack.Direction.NONE);
        status.setId("status");

        GridPane form = new GridPane();
        form.setHgap(8);
        form.setVgap(6);
        int row = 0;
        form.addRow(row++, new Label("Kind"), kind);
        form.addRow(row++, new Label("Unit"), unit);
        form.addRow(row++, new Label("Count"), count);
        form.addRow(row++, new Label("PIN"), pin);
        form.addRow(row++, new Label("Amount"), amount);
        form.addRow(row++, new Label("Fruit"), fruit);
        VBox center = new VBox(8, new HBox(8, toggle, crumbs), form, browser, stack, status);
        BorderPane root = new BorderPane(center);
        root.setLeft(panel);
        return root;
    }
}
