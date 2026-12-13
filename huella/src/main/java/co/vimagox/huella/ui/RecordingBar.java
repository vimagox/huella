package co.vimagox.huella.ui;

import co.vimagox.huella.Player;
import co.vimagox.huella.Recorder;
import co.vimagox.huella.Report;
import co.vimagox.huella.Script;
import co.vimagox.huella.Step;
import co.vimagox.huella.format.ScriptFormat;
import javafx.collections.FXCollections;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.stage.Window;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * A small window beside an app's window to record a session, play it back and save it: Record and Stop, Play, Save,
 * Clear, and the steps as they grow. Nothing is shown until the app asks ({@link #show(Window)}, or a shortcut it
 * installs with {@link #installShortcut(Window, KeyCombination)}). The bar's own window is never recorded nor searched
 * by a replay. Typed text is hidden by default: it is saved apart, so the person chooses what to share. Use it on the
 * UI thread.
 */
public final class RecordingBar {

    private static final Map<Window, RecordingBar> BARS = new WeakHashMap<>();
    private static final Map<Window, KeyCombination> SHORTCUTS = new WeakHashMap<>();

    private final Window app;
    private final Stage stage = new Stage(StageStyle.UTILITY);
    private final ToggleButton record = new ToggleButton("Record");
    private final Button play = new Button("Play");
    private final Button save = new Button("Save…");
    private final Button clear = new Button("Clear");
    private final CheckBox hideText = new CheckBox("Hide typed text");
    private final ListView<Step> steps = new ListView<>();
    private final Label status = new Label("Not recording");
    private Recorder recorder;

    private RecordingBar(Window app) {
        this.app = app;
        hideText.setSelected(true);
        record.setOnAction(e -> {
            if (record.isSelected()) {
                record();
            } else {
                stop();
            }
        });
        play.setOnAction(e -> play());
        save.setOnAction(e -> chooseAndSave());
        clear.setOnAction(e -> clear());
        steps.setCellFactory(list -> new ListCell<Step>() {
            @Override
            protected void updateItem(Step step, boolean empty) {
                super.updateItem(step, empty);
                setText(empty || step == null ? null : ScriptFormat.write(step));
            }
        });
        steps.setPrefSize(420, 220);
        Region gap = new Region();
        HBox.setHgrow(gap, Priority.ALWAYS);
        HBox buttons = new HBox(6, record, play, save, clear, gap, hideText);
        buttons.setPadding(new Insets(6));
        status.setPadding(new Insets(4, 6, 4, 6));
        BorderPane root = new BorderPane(steps, buttons, null, status, null);
        root.getProperties().put(Recorder.IGNORED, Boolean.TRUE);
        stage.setTitle("Huella");
        stage.setScene(new Scene(root));
        if (app != null) {
            stage.initOwner(app);
        }
        // the app's shortcut closes the bar from the bar too
        stage.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            KeyCombination keys = SHORTCUTS.get(app);
            if (keys != null && keys.match(e)) {
                close();
                e.consume();
            }
        });
        stage.setOnHidden(e -> {
            stop();
            BARS.remove(app);
        });
        refresh();
    }

    /** Shows the bar for {@code app}'s window, a new one or the one already showing. */
    public static RecordingBar show(Window app) {
        Objects.requireNonNull(app, "app");
        RecordingBar bar = BARS.get(app);
        if (bar == null) {
            bar = new RecordingBar(app);
            BARS.put(app, bar);
        }
        bar.stage.show();
        bar.stage.toFront();
        return bar;
    }

    /** The bar of {@code app}'s window, or null. */
    static RecordingBar of(Window app) {
        return BARS.get(app);
    }

    /**
     * Shows or closes the bar when {@code keys} are pressed in {@code app}'s window. Off until the app calls this: a
     * build for testers or a debug flag, say. Returns what takes the shortcut off again.
     */
    public static Runnable installShortcut(Window app, KeyCombination keys) {
        Objects.requireNonNull(keys, "keys");
        EventHandler<KeyEvent> handler = e -> {
            if (keys.match(e)) {
                RecordingBar bar = BARS.get(app);
                if (bar != null && bar.stage.isShowing()) {
                    bar.close();
                } else {
                    show(app);
                }
                e.consume();
            }
        };
        app.addEventFilter(KeyEvent.KEY_PRESSED, handler);
        SHORTCUTS.put(app, keys);
        return () -> {
            app.removeEventFilter(KeyEvent.KEY_PRESSED, handler);
            SHORTCUTS.remove(app);
        };
    }

    /** Starts recording, or goes on recording after a stop; the steps so far stay. */
    public void record() {
        if (recorder == null) {
            recorder = hideText.isSelected() ? Recorder.hidingText() : Recorder.create();
            recorder.steps().addListener((javafx.collections.ListChangeListener<Step>) c -> {
                refresh();
                steps.scrollTo(steps.getItems().size() - 1);
            });
            steps.setItems(recorder.steps());
        }
        recorder.attach(app);
        record.setSelected(true);
        status.setText("Recording");
        refresh();
    }

    /** Stops recording; the steps stay. */
    public void stop() {
        if (recorder != null && record.isSelected()) {
            recorder.stop();
            status.setText(recorder.steps().size() + " steps");
        }
        record.setSelected(false);
        refresh();
    }

    /** Plays the steps so far in the app's window, with the hidden texts' values; the bar shows how it went. */
    public CompletableFuture<Report> play() {
        stop();
        if (recorder == null || recorder.steps().isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        status.setText("Playing");
        play.setDisable(true);
        CompletableFuture<Report> report = Player.start(recorder.script(), app,
                Player.options().variables(recorder.hiddenValues()));
        report.whenComplete((r, error) -> javafx.application.Platform.runLater(() -> {
            status.setText(error != null ? "Failed: " + error.getMessage()
                    : r.passed() ? "Played: every step passed" : "Failed at step " + r.failure().index() + ": "
                    + r.reason());
            refresh();
        }));
        return report;
    }

    /**
     * Saves the script to {@code file}. The hidden texts' values, if any, go to a file of their own beside it
     * ({@code name.values.csv}: a table with one row, which a replay takes), so the person chooses whether to send it.
     * Secrets are never saved. Returns the files written.
     */
    public List<Path> save(Path file) throws IOException {
        List<Path> written = new ArrayList<>();
        Script script = script();
        ScriptFormat.write(script, file);
        written.add(file);
        Map<String, String> hidden = recorder == null ? java.util.Collections.<String, String>emptyMap()
                : recorder.hiddenValues();
        if (!hidden.isEmpty()) {
            Path values = valuesFile(file);
            StringBuilder head = new StringBuilder();
            StringBuilder row = new StringBuilder();
            for (Map.Entry<String, String> e : hidden.entrySet()) {
                head.append(head.length() == 0 ? "" : ",").append(csv(e.getKey()));
                row.append(row.length() == 0 ? "" : ",").append(csv(e.getValue()));
            }
            Files.write(values, (head + "\r\n" + row + "\r\n").getBytes(StandardCharsets.UTF_8));
            written.add(values);
        }
        status.setText("Saved " + file.getFileName());
        return written;
    }

    /** The steps so far as a script, without the hidden values. */
    public Script script() {
        return recorder == null ? Script.builder().build() : recorder.script();
    }

    /** Forgets the steps, and stops recording. */
    public void clear() {
        stop();
        recorder = null;
        steps.setItems(FXCollections.<Step>observableArrayList());
        status.setText("Not recording");
        refresh();
    }

    /** Stops recording and closes the bar. */
    public void close() {
        stop();
        stage.hide();
    }

    /** The bar's own window. */
    public Stage window() {
        return stage;
    }

    private void chooseAndSave() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save the steps");
        chooser.setInitialFileName("steps.huella");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Huella scripts", "*.huella"));
        File file = chooser.showSaveDialog(stage);
        if (file == null) {
            return;
        }
        try {
            save(file.toPath());
        } catch (IOException e) {
            status.setText("Not saved: " + e.getMessage());
        }
    }

    private void refresh() {
        boolean has = recorder != null && !recorder.steps().isEmpty();
        record.setText(record.isSelected() ? "Stop" : "Record");
        hideText.setDisable(recorder != null);
        play.setDisable(!has || record.isSelected());
        save.setDisable(!has);
        clear.setDisable(recorder == null);
    }

    static Path valuesFile(Path script) {
        String name = script.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return script.resolveSibling((dot > 0 ? name.substring(0, dot) : name) + ".values.csv");
    }

    private static String csv(String v) {
        boolean quote = v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0
                || !v.trim().equals(v);
        return quote ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
