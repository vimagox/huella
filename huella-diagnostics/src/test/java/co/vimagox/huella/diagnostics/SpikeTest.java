package co.vimagox.huella.diagnostics;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * The spike: what JavaFX's public API lets diagnostics see, on every JavaFX. Each test prints what it found, so the
 * design can say exactly what is caught and what is not.
 */
public class SpikeTest {

    private final FxRobot robot = new FxRobot();
    private final List<Throwable> seen = new CopyOnWriteArrayList<>();
    private final List<Throwable> chained = new CopyOnWriteArrayList<>();
    private Thread.UncaughtExceptionHandler fxBefore;
    private Thread.UncaughtExceptionHandler defaultBefore;
    private Stage stage;

    private static final List<Object> KEPT = Collections.synchronizedList(new ArrayList<>());

    private static <T> T fx(Callable<T> work) throws Exception {
        T t = WaitForAsyncUtils.asyncFx(work).get(30, TimeUnit.SECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        return t;
    }

    private static void say(String what) {
        System.out.println("SPIKE java " + System.getProperty("java.specification.version") + " javafx "
                + System.getProperty("javafx.runtime.version") + ": " + what);
    }

    @Before
    public void start() throws Exception {
        FxToolkit.registerPrimaryStage();
        // the FX thread's handler, chained to the one it had (a ThreadGroup when none was set: it passes on)
        fx(() -> {
            Thread fxThread = Thread.currentThread();
            fxBefore = fxThread.getUncaughtExceptionHandler();
            fxThread.setUncaughtExceptionHandler((t, e) -> {
                seen.add(e);
                chained.add(e);
            });
            return null;
        });
        defaultBefore = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> seen.add(e));
    }

    @After
    public void stop() throws Exception {
        fx(() -> {
            Thread.currentThread().setUncaughtExceptionHandler(fxBefore);
            if (stage != null) {
                stage.close();
            }
            return null;
        });
        Thread.setDefaultUncaughtExceptionHandler(defaultBefore);
        KEPT.clear();
    }

    private Button show(Runnable onAction) throws Exception {
        return fx(() -> {
            Button b = new Button("Go");
            b.setId("go");
            b.setOnAction(e -> onAction.run());
            stage = new Stage();
            stage.setScene(new Scene(new VBox(b, new Label("x")), 200, 100));
            stage.setTitle("Spike");
            stage.show();
            stage.toFront();
            return b;
        });
    }

    private void until(String what, Callable<Boolean> c) throws Exception {
        long end = System.currentTimeMillis() + 5000;
        while (!c.call()) {
            if (System.currentTimeMillis() > end) {
                throw new AssertionError("waited for " + what);
            }
            Thread.sleep(20);
        }
    }

    @Test
    public void anEventHandlerThatThrowsReachesTheFxThreadsHandler() throws Exception {
        Button b = show(() -> {
            throw new IllegalStateException("from a handler");
        });
        robot.clickOn(b);
        until("the handler's exception", () -> !seen.isEmpty());
        assertEquals("from a handler", seen.get(0).getMessage());
        say("event handler exception -> FX thread handler: " + seen.get(0));
        // and the FX thread goes on
        assertEquals(Boolean.TRUE, fx(() -> true));
    }

    @Test
    public void runLaterListenersAndAnimationsReachItToo() throws Exception {
        Platform.runLater(() -> {
            throw new IllegalStateException("from runLater");
        });
        until("runLater's", () -> seen.size() >= 1);
        fx(() -> {
            SimpleStringProperty p = new SimpleStringProperty("a");
            p.addListener((o, was, now) -> {
                throw new IllegalStateException("from a listener");
            });
            p.set("b");
            return null;
        });
        until("the listener's", () -> seen.size() >= 2);
        fx(() -> {
            Timeline t = new Timeline(new KeyFrame(Duration.millis(10), e -> {
                throw new IllegalStateException("from an animation");
            }));
            t.play();
            return null;
        });
        until("the animation's", () -> seen.size() >= 3);
        List<String> messages = new ArrayList<>();
        for (Throwable e : seen) {
            messages.add(e.getMessage());
        }
        say("runLater, listener, animation -> " + messages);
        assertTrue(messages.containsAll(java.util.Arrays.asList("from runLater", "from a listener",
                "from an animation")));
    }

    @Test
    public void aBackgroundThreadIsSeenAFailedTaskIsNot() throws Exception {
        Thread t = new Thread(() -> {
            throw new IllegalStateException("from a thread");
        });
        t.start();
        t.join();
        until("the thread's", () -> !seen.isEmpty());
        assertEquals("from a thread", seen.get(0).getMessage());

        Task<Void> task = new Task<Void>() {
            @Override
            protected Void call() {
                throw new IllegalStateException("from a task");
            }
        };
        AtomicReference<Throwable> watched = new AtomicReference<>();
        task.exceptionProperty().addListener((o, was, now) -> watched.set(now));
        Thread worker = new Thread(task);
        worker.start();
        worker.join();
        until("the task to fail", () -> watched.get() != null);
        Thread.sleep(200);
        WaitForAsyncUtils.waitForFxEvents();
        say("thread -> default handler: yes; failed Task -> any handler: " + (seen.size() > 1)
                + "; Task watched: " + watched.get());
        assertEquals("a failed Task reaches no handler", 1, seen.size());
    }

    @Test
    public void aWatchdogSeesAStallAndWhereTheFxThreadIs() throws Exception {
        Thread fxThread = fx(Thread::currentThread);
        AtomicLong beat = new AtomicLong(System.nanoTime());
        AtomicReference<StackTraceElement[]> sample = new AtomicReference<>();
        AtomicLong longest = new AtomicLong();
        Thread dog = new Thread(() -> {
            boolean asked = false;
            while (!Thread.currentThread().isInterrupted()) {
                if (!asked) {
                    asked = true;
                    Platform.runLater(() -> beat.set(System.nanoTime()));
                }
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    return;
                }
                long late = (System.nanoTime() - beat.get()) / 1_000_000L;
                if (late < 100) {
                    asked = false;
                } else if (late > 300 && sample.get() == null) {
                    sample.set(fxThread.getStackTrace());
                }
                longest.set(Math.max(longest.get(), late));
            }
        }, "spike watchdog");
        dog.setDaemon(true);
        dog.start();
        Button b = show(SpikeTest::slowSave);
        robot.clickOn(b);
        until("the stall to be sampled", () -> sample.get() != null);
        dog.interrupt();
        boolean found = false;
        for (StackTraceElement f : sample.get()) {
            if (f.getMethodName().equals("slowSave")) {
                found = true;
            }
        }
        say("stall sampled: slowSave on the stack " + found + ", longest gap " + longest.get() + " ms, top frame "
                + sample.get()[0]);
        assertTrue(found);
    }

    private static void slowSave() {
        try {
            Thread.sleep(800);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Forced collections with pulses between, until the reference clears or the tries run out.
    private static int collected(WeakReference<?> ref, int tries) throws Exception {
        for (int i = 1; i <= tries; i++) {
            fx(() -> null);
            System.gc();
            Thread.sleep(50);
            if (ref.get() == null) {
                return i;
            }
        }
        return -1;
    }

    // Headless Monocle before 21 (Java 8 and 17 here) keeps every closed window; the platforms themselves do not.
    static boolean headlessKeepsWindows() {
        String v = System.getProperty("java.specification.version");
        return "Monocle".equals(System.getProperty("glass.platform"))
                && (v.startsWith("1.") || Integer.parseInt(v) < 21);
    }

    @Test
    public void aClosedWindowAndDialogAreCollectedAKeptOneIsNot() throws Exception {
        org.junit.Assume.assumeFalse("headless Monocle keeps closed windows here", headlessKeepsWindows());
        WeakReference<Stage> window = fx(() -> {
            Stage s = new Stage();
            s.setScene(new Scene(new VBox(new Button("OK"), new Label("Settings")), 200, 100));
            s.setTitle("Settings");
            s.show();
            return new WeakReference<>(s);
        });
        WeakReference<Scene> scene = fx(() -> new WeakReference<>(window.get().getScene()));
        fx(() -> {
            window.get().close();
            return null;
        });
        int windowTries = collected(window, 20);
        int sceneTries = collected(scene, 20);

        WeakReference<Dialog<ButtonType>> dialog = fx(() -> {
            Dialog<ButtonType> d = new Dialog<>();
            d.setTitle("Delete");
            d.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
            d.show();
            return new WeakReference<>(d);
        });
        fx(() -> {
            dialog.get().close();
            return null;
        });
        int dialogTries = collected(dialog, 20);

        WeakReference<Stage> kept = fx(() -> {
            Stage s = new Stage();
            s.setScene(new Scene(new VBox(new Label("Kept")), 200, 100));
            s.show();
            KEPT.add(s);
            return new WeakReference<>(s);
        });
        fx(() -> {
            kept.get().close();
            return null;
        });
        int keptTries = collected(kept, 10);
        say("collected after tries: window " + windowTries + ", scene " + sceneTries + ", dialog " + dialogTries
                + ", kept " + keptTries);
        assertTrue("the window was collected", windowTries > 0);
        assertTrue("the scene was collected", sceneTries > 0);
        assertTrue("the dialog was collected", dialogTries > 0);
        assertEquals("the kept one stays", -1, keptTries);
        assertNotNull(kept.get());
        assertNull(window.get());
    }
}
