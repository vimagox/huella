package co.vimagox.huella.diagnostics.demo;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.diagnostics.Diagnostics;
import co.vimagox.huella.ui.RecordingBar;
import javafx.application.Application;
import javafx.scene.input.KeyCombination;
import javafx.stage.Stage;

/**
 * The demo app with the recording bar on {@code Shortcut+Shift+R} and diagnostics on, for
 * {@code ./gradlew :huella-diagnostics:demo}: what the bar records goes in its bug report with what diagnostics found.
 * A plain class with {@code main}, so JavaFX 11 and later start it from the class path.
 */
public final class DemoWithDiagnostics {

    private DemoWithDiagnostics() {
    }

    /** The demo's window, the bar's shortcut on it, and diagnostics for the bar's recordings. */
    public static final class App extends Application {
        private Diagnostics diagnostics;

        @Override
        public void start(Stage stage) {
            new DemoApp().start(stage);
            diagnostics = Diagnostics.start();
            RecordingBar.observe(diagnostics.observer());
            KeyCombination keys = KeyCombination.keyCombination("Shortcut+Shift+R");
            RecordingBar.installShortcut(stage, keys);
            System.out.println(keys.getDisplayText() + " shows the recording bar; diagnostics are on");
            System.out.println("Tools: Recalculate stalls, Refresh throws where no one sees it,"
                    + " Settings… and Preferences… open windows");
        }

        @Override
        public void stop() {
            diagnostics.close();
        }
    }

    public static void main(String[] args) {
        Application.launch(App.class, args);
    }
}
