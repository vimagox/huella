package co.vimagox.huella.cli;

import co.vimagox.huella.control.Attachments;
import co.vimagox.huella.control.Control;
import javafx.scene.control.Label;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** An app that includes Huella opens the control itself; the command line reaches it, on every JavaFX. */
public class AttachedAppTest {

    private Stage stage;
    private Control control;

    private static <T> T fx(Callable<T> work) throws Exception {
        T t = WaitForAsyncUtils.asyncFx(work).get(30, TimeUnit.SECONDS);
        WaitForAsyncUtils.waitForFxEvents();
        return t;
    }

    @Before
    public void showTheApp() throws Exception {
        FxToolkit.registerPrimaryStage();
        stage = fx(() -> {
            Stage s = new Stage();
            new FormApp().start(s);
            return s;
        });
    }

    @After
    public void closeTheApp() throws Exception {
        if (control != null) {
            control.close();
        }
        fx(() -> {
            stage.close();
            return null;
        });
    }

    @Test
    public void theCommandLineRunsAScriptInTheAppThatOpenedIt() throws Exception {
        Path folder = Files.createTempDirectory("huella-control");
        ByteArrayOutputStream log = new ByteArrayOutputStream();
        control = Control.start(stage, folder, Main.utf8(log));
        List<Attachments.Entry> entries = Attachments.list(folder);
        assertEquals(1, entries.size());
        String pid = entries.get(0).pid;
        assertTrue(new String(log.toByteArray(), StandardCharsets.UTF_8).contains("huella --attach " + pid));

        CliTest.Ran targets = CliTest.huella("targets", "--attach", "--attach-folder", folder.toString());
        assertEquals(targets.toString(), 0, targets.code);
        assertTrue(targets.out, targets.out.contains("#name"));

        Path script = CliTest.file(folder, "save.huella", CliTest.SAVE);
        CliTest.Ran run = CliTest.huella("run", script.toString(), "--var", "name=Ana",
                "--attach", pid, "--attach-folder", folder.toString());
        assertEquals(run.toString(), 0, run.code);
        assertEquals("Saved Ana", fx(() -> ((Label) stage.getScene().lookup("#status")).getText()));

        control.close();
        assertFalse("closing removes the file", Files.exists(entries.get(0).file));
        control = null;
    }
}
