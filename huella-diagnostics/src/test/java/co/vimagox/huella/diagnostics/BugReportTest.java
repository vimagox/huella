package co.vimagox.huella.diagnostics;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.ui.RecordingBar;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxRobot;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The recording bar's bug report: what diagnostics found while a person recorded, under each step. */
public class BugReportTest {

    private final FxRobot robot = new FxRobot();
    private Stage stage;
    private Diagnostics diagnostics;
    private Runnable unobserve;
    private RecordingBar bar;

    private static <T> T fx(Callable<T> work) throws Exception {
        T t = WaitForAsyncUtils.asyncFx(work).get(30, TimeUnit.SECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        return t;
    }

    @Before
    public void show() throws Exception {
        FxToolkit.registerPrimaryStage();
        WaitForAsyncUtils.autoCheckException = false;
        stage = fx(() -> {
            Stage s = new Stage();
            s.setTitle("Huella demo");
            s.setScene(new Scene(new DemoApp().build(), 720, 560));
            s.setX(0);
            s.setY(0);
            s.show();
            s.toFront();
            return s;
        });
        diagnostics = Diagnostics.start();
        unobserve = RecordingBar.observe(diagnostics.observer());
    }

    @After
    public void close() throws Exception {
        unobserve.run();
        diagnostics.close();
        fx(() -> {
            if (bar != null) {
                bar.close();
            }
            stage.close();
            return null;
        });
        FxToolkit.cleanupStages();
        WaitForAsyncUtils.clearExceptions();
        WaitForAsyncUtils.autoCheckException = true;
    }

    @Test
    public void whatWasFoundWhileRecordingIsSavedUnderItsStep() throws Exception {
        bar = fx(() -> {
            RecordingBar b = RecordingBar.show(stage);
            b.record();
            stage.toFront();
            return b;
        });
        robot.clickOn("Tools").clickOn("Recalculate");
        WaitForAsyncUtils.waitForFxEvents();
        robot.clickOn("Tools").clickOn("Refresh");
        WaitForAsyncUtils.waitForFxEvents();
        fx(() -> {
            bar.stop();
            return null;
        });
        Path dir = Files.createTempDirectory("huella-bug");
        List<Path> written = fx(() -> bar.save(dir.resolve("bug.huella")));
        assertEquals(written.toString(), 2, written.size());
        assertEquals("bug.findings.txt", written.get(1).getFileName().toString());
        String text = new String(Files.readAllBytes(written.get(1)), StandardCharsets.UTF_8);
        System.out.println("BUG REPORT java " + System.getProperty("java.specification.version") + "\n"
                + new String(Files.readAllBytes(written.get(0)), StandardCharsets.UTF_8) + "---\n" + text);
        assertTrue(text, text.startsWith("Found while recording, each under the step it followed.\n"));
        assertTrue(text, text.contains("\nstep 1: press menu \"Tools › Recalculate\"\n  the UI thread was blocked "));
        assertTrue(text, text.contains("\nstep 2: press menu \"Tools › Refresh\"\n  an exception no one caught, in"
                + " the UI thread: java.lang.IllegalStateException (message hidden)\n  "));
        assertFalse(text, text.contains("the list is gone"));
    }
}
