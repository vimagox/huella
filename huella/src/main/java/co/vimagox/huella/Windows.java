package co.vimagox.huella;

import javafx.collections.ObservableList;
import javafx.stage.PopupWindow;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;

/** The app's windows. {@code Window.getWindows()} is JavaFX 9 and later: found by reflection, absent on 8. */
final class Windows {

    private Windows() {
    }

    /** Every window JavaFX shows, as it changes; null on JavaFX 8. */
    @SuppressWarnings("unchecked")
    static ObservableList<Window> all() {
        try {
            return (ObservableList<Window>) Window.class.getMethod("getWindows").invoke(null);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** The showing windows to look in: {@code main} first, then the others JavaFX knows of, then {@code more}. */
    static List<Window> showing(Window main, List<Window> more) {
        List<Window> windows = new ArrayList<>();
        windows.add(main);
        List<Window> all = all();
        if (all != null) {
            for (Window w : new ArrayList<>(all)) {
                if (w != main && w.isShowing() && !(w instanceof PopupWindow) && !ignored(w)) {
                    windows.add(w);
                }
            }
        }
        for (Window w : more) {
            if (!windows.contains(w) && w.isShowing()) {
                windows.add(w);
            }
        }
        return windows;
    }

    /** Whether a window's root says it is Huella's own or the app's tool's, not the app's. */
    static boolean ignored(Window w) {
        Object mark = w.getScene() == null || w.getScene().getRoot() == null ? null
                : w.getScene().getRoot().getProperties().get(Recorder.IGNORED);
        return Boolean.TRUE.equals(mark) || "true".equals(mark);
    }

    /** The title of a window, or null. */
    static String title(Window w) {
        return w instanceof Stage ? ((Stage) w).getTitle() : null;
    }
}
