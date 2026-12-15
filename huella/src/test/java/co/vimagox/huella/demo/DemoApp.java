package co.vimagox.huella.demo;

import javafx.application.Application;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.WeakChangeListener;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuBar;
import javafx.scene.control.MenuItem;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Slider;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * The app the tests record and replay: one of each standard control, ids on some targets and none on others, and two
 * "Save" buttons in different tabs so names have to tell them apart.
 */
public final class DemoApp extends Application {

    /** A row of the table. */
    public static final class Item {
        private final String name;
        private final String kind;
        private final double weight;

        public Item(String name, String kind, double weight) {
            this.name = name;
            this.kind = kind;
            this.weight = weight;
        }

        public String getName() {
            return name;
        }

        public String getKind() {
            return kind;
        }

        public double getWeight() {
            return weight;
        }
    }

    /** What a test reads after driving the app: the last action the app saw. */
    public final Label status = new Label("Ready");

    @Override
    public void start(Stage stage) {
        stage.setTitle("Huella demo");
        stage.setScene(new Scene(build(), 720, 520));
        stage.show();
    }

    /** The app's content, without a window, for tests that place it themselves. */
    public BorderPane build() {
        BorderPane root = new BorderPane();
        root.setTop(menu());
        TabPane tabs = new TabPane(
                new Tab("Form", form()),
                new Tab("Data", data()));
        tabs.setId("tabs");
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        root.setCenter(tabs);
        status.setId("status");
        status.setPadding(new Insets(4, 8, 4, 8));
        root.setBottom(status);
        return root;
    }

    private MenuBar menu() {
        MenuItem open = new MenuItem("Open…");
        open.setId("menu-open");
        open.setOnAction(e -> status.setText("Opened"));
        MenuItem quit = new MenuItem("Quit");
        quit.setOnAction(e -> status.setText("Quit"));
        Menu file = new Menu("File", null, open, quit);
        MenuItem about = new MenuItem("About");
        about.setOnAction(e -> about());
        return new MenuBar(file, tools(), new Menu("Help", null, about));
    }

    /** An app-wide setting, longer-lived than any window that shows it. */
    public static final StringProperty THEME = new SimpleStringProperty("light");

    // Mistakes for diagnostics to find: an exception no one sees, a blocked UI thread, a window kept in memory.
    private Menu tools() {
        MenuItem export = new MenuItem("Export");
        export.setOnAction(e -> {
            status.setText("Exporting");
            throw new IllegalStateException("no folder to export to");
        });
        MenuItem refresh = new MenuItem("Refresh");
        refresh.setOnAction(e -> {
            status.setText("Refreshed");
            // later, outside any handler: only the UI thread's uncaught-exception handler sees it
            javafx.application.Platform.runLater(() -> {
                throw new IllegalStateException("the list is gone");
            });
        });
        MenuItem recalculate = new MenuItem("Recalculate");
        recalculate.setOnAction(e -> recalculate());
        MenuItem settings = new MenuItem("Settings…");
        settings.setOnAction(e -> settings());
        MenuItem preferences = new MenuItem("Preferences…");
        preferences.setOnAction(e -> preferences());
        return new Menu("Tools", null, export, refresh, recalculate, settings, preferences);
    }

    private void recalculate() {
        try {
            Thread.sleep(800);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        status.setText("Recalculated");
    }

    // Listens to the theme weakly: the window may go once closed.
    private void settings() {
        Label theme = new Label("Theme: " + THEME.get());
        ChangeListener<String> follow = (o, was, now) -> theme.setText("Theme: " + now);
        theme.getProperties().put("listener", follow);
        THEME.addListener(new WeakChangeListener<>(follow));
        window("Settings", theme);
    }

    // Listens to the theme strongly and never stops: the window stays in memory after it closes.
    private void preferences() {
        Label theme = new Label("Theme: " + THEME.get());
        THEME.addListener((o, was, now) -> theme.setText("Theme: " + now));
        window("Preferences", theme);
    }

    private void window(String title, Label content) {
        Stage stage = new Stage();
        stage.setTitle(title);
        Button close = new Button("Close");
        close.setOnAction(e -> stage.close());
        VBox box = new VBox(8, content, close);
        box.setPadding(new Insets(12));
        stage.setScene(new Scene(box, 260, 120));
        stage.show();
    }

    // A form: labelled fields (labelFor) with and without ids, a password, and a Save.
    private GridPane form() {
        GridPane grid = new GridPane();
        grid.setHgap(8);
        grid.setVgap(8);
        grid.setPadding(new Insets(12));

        TextField name = new TextField();
        name.setId("name");
        TextField weight = new TextField();
        weight.setPromptText("kg");
        PasswordField password = new PasswordField();
        password.setId("password");
        CheckBox fresh = new CheckBox("Fresh");
        ComboBox<String> food = new ComboBox<>(FXCollections.observableArrayList("Apples", "Pears", "Plums"));
        food.setId("food");
        Slider amount = new Slider(0, 10, 2);
        amount.setShowTickLabels(true);
        Button save = new Button("Save");
        save.setOnAction(e -> status.setText("Saved " + name.getText()));
        Button delete = new Button("Delete…");
        delete.setId("delete");
        delete.setOnAction(e -> confirmDelete());

        int row = 0;
        row = field(grid, row, "Name", name);
        row = field(grid, row, "Weight", weight);
        row = field(grid, row, "Password", password);
        row = field(grid, row, "Food", food);
        row = field(grid, row, "Amount", amount);
        grid.add(fresh, 1, row++);
        grid.add(new HBox(8, save, delete), 1, row);
        return grid;
    }

    private static int field(GridPane grid, int row, String text, javafx.scene.Node node) {
        Label label = new Label(text);
        label.setLabelFor(node);
        grid.add(label, 0, row);
        grid.add(node, 1, row);
        return row + 1;
    }

    // Data: a list, a table and a tree, none with an id, and a second Save.
    private VBox data() {
        ListView<String> list = new ListView<>(FXCollections.observableArrayList("Monday", "Tuesday", "Wednesday"));
        list.setPrefHeight(90);

        TableView<Item> table = new TableView<>(FXCollections.observableArrayList(
                new Item("Apples", "Fruit", 1.5),
                new Item("Leeks", "Vegetable", 0.8),
                new Item("Pears", "Fruit", 2.0)));
        table.getColumns().add(column("Name", "name"));
        table.getColumns().add(column("Kind", "kind"));
        table.getColumns().add(column("Weight", "weight"));
        table.setPrefHeight(130);

        TreeItem<String> fruit = new TreeItem<>("Fruit");
        fruit.getChildren().add(new TreeItem<>("Apples"));
        fruit.getChildren().add(new TreeItem<>("Pears"));
        TreeItem<String> vegetables = new TreeItem<>("Vegetables");
        vegetables.getChildren().add(new TreeItem<>("Leeks"));
        TreeItem<String> all = new TreeItem<>("Food");
        all.getChildren().add(fruit);
        all.getChildren().add(vegetables);
        all.setExpanded(true);
        TreeView<String> tree = new TreeView<>(all);
        tree.setPrefHeight(130);

        Button save = new Button("Save");
        save.setOnAction(e -> status.setText("Saved data"));

        VBox box = new VBox(8, list, table, tree, save);
        box.setPadding(new Insets(12));
        return box;
    }

    private static TableColumn<Item, Object> column(String title, String property) {
        TableColumn<Item, Object> column = new TableColumn<>(title);
        column.setCellValueFactory(new PropertyValueFactory<>(property));
        return column;
    }

    // Shown, not waited for: showAndWait would block a test on the UI thread.
    private void confirmDelete() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Delete");
        dialog.setContentText("Delete this item?");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        dialog.setOnHidden(e -> status.setText(dialog.getResult() == ButtonType.OK ? "Deleted" : "Kept"));
        dialog.show();
    }

    private void about() {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("About");
        dialog.setContentText("Huella demo");
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.show();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
