package co.vimagox.huella.attach;

import javafx.application.Application;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/** An app that knows nothing of Huella: a note, a button and a status. */
public class NoteApp extends Application {

    /** Its content, for a window of a test's own. */
    static Parent content() {
        TextField note = new TextField();
        note.setId("note");
        Label status = new Label("Ready");
        status.setId("status");
        Button keep = new Button("Keep");
        keep.setOnAction(e -> status.setText("Kept " + note.getText()));
        return new VBox(8, note, keep, status);
    }

    @Override
    public void start(Stage stage) {
        stage.setScene(new Scene(content(), 300, 200));
        stage.setTitle("Notes");
        stage.show();
    }

    /** A plain main, as an app is started with java -javaagent:... -cp ... Main. */
    public static final class Main {
        public static void main(String[] args) {
            Application.launch(NoteApp.class, args);
        }
    }
}
