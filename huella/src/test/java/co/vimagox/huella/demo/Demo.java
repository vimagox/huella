package co.vimagox.huella.demo;

import co.vimagox.huella.ui.RecordingBar;
import javafx.application.Application;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;

/**
 * The demo app with Huella in it, for {@code ./gradlew :huella:demo}: the recording bar on {@code Shortcut+Shift+R}, as
 * an app that includes Huella puts it. A plain class with {@code main}, so JavaFX 11 and later start it from the class
 * path; {@link DemoApp} itself stays free of Huella, for the agent to put it in.
 */
public final class Demo {

    private Demo() {
    }

    /** The demo's window, then the shortcut on it. */
    public static final class WithHuella extends Application {
        @Override
        public void start(Stage stage) {
            new DemoApp().start(stage);
            KeyCombination keys = KeyCombination.keyCombination("Shortcut+Shift+R");
            RecordingBar.installShortcut(stage, keys);
            System.out.println(keys.getDisplayText() + " shows the recording bar");
        }
    }

    public static void main(String[] args) {
        Application.launch(WithHuella.class, args);
    }
}
