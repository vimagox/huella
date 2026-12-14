package co.vimagox.huella.cli;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/** The app the command line's tests start in a JVM of their own: a name, a check box, a button and a status. */
public class FormApp extends Application {

    @Override
    public void start(Stage stage) {
        Label nameLabel = new Label("Name");
        TextField name = new TextField();
        name.setId("name");
        nameLabel.setLabelFor(name);
        CheckBox fresh = new CheckBox("Fresh");
        Label status = new Label("Ready");
        status.setId("status");
        Button save = new Button("Save");
        save.setOnAction(e -> status.setText("Saved " + name.getText() + (fresh.isSelected() ? ", fresh" : "")));
        stage.setScene(new Scene(new VBox(8, nameLabel, name, fresh, save, status), 320, 220));
        stage.setTitle("Form");
        stage.show();
    }

    /** Started through a plain main, as most apps are. */
    public static final class Plain {
        public static void main(String[] args) {
            Application.launch(FormApp.class, args);
        }
    }
}
