package co.vimagox.huella.diagnostics;

import co.vimagox.huella.Note;
import co.vimagox.huella.Player;
import co.vimagox.huella.Report;
import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.ScriptFormat;
import javafx.concurrent.Task;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** Diagnostics on the demo: a hidden exception, a stall and windows released or not, each on its step. */
public class DiagnosticsTest {

    private Stage stage;
    private Diagnostics diagnostics;
    private Thread.UncaughtExceptionHandler defaultBefore;

    // Headless Monocle before 21 (Java 8 and 17 here) keeps every closed window; the platforms themselves do not.
    static boolean headlessKeepsWindows() {
        String v = System.getProperty("java.specification.version");
        return "Monocle".equals(System.getProperty("glass.platform"))
                && (v.startsWith("1.") || Integer.parseInt(v) < 21);
    }

    // JavaFX 8 lists no windows: neither the player nor diagnostics sees one the app opens.
    static void assumeWindowsListed() {
        Assume.assumeTrue("JavaFX 8 lists no windows", Diagnostics.allWindows() != null);
    }

    @Before
    public void show() throws Exception {
        FxToolkit.registerPrimaryStage();
        // the demo's exceptions are expected here: TestFX's own handler is told of them too, and must not fail the test
        WaitForAsyncUtils.autoCheckException = false;
        defaultBefore = Thread.getDefaultUncaughtExceptionHandler();
        stage = WaitForAsyncUtils.asyncFx(() -> {
            Stage s = new Stage();
            s.setTitle("Huella demo");
            s.setScene(new Scene(new DemoApp().build(), 720, 560));
            s.show();
            return s;
        }).get();
    }

    @After
    public void close() throws Exception {
        if (diagnostics != null) {
            diagnostics.close();
        }
        assertEquals("the default handler is put back", defaultBefore, Thread.getDefaultUncaughtExceptionHandler());
        WaitForAsyncUtils.asyncFx(() -> stage.close()).get();
        FxToolkit.cleanupStages();
        WaitForAsyncUtils.clearExceptions();
        WaitForAsyncUtils.autoCheckException = true;
    }

    @Test
    public void anExceptionNoOneCaughtFailsItsStepAndAStallIsANote() throws Exception {
        diagnostics = Diagnostics.start();
        Report report = Player.play(ScriptFormat.read("press menu \"Tools › Recalculate\"\n"
                + "expect #status shows \"Recalculated\"\n"
                + "press menu \"Tools › Refresh\"\n"
                + "expect #status shows \"Refreshed\"\n"), stage, Player.options().observer(diagnostics.observer()));
        print(report);
        List<Note> recalculate = report.results().get(0).notes();
        assertEquals(Report.Status.PASSED, report.results().get(0).status());
        assertEquals(recalculate.toString(), 1, recalculate.size());
        assertTrue(recalculate.get(0).text(), recalculate.get(0).text().matches("the UI thread was blocked \\d+ ms, in"
                + " co\\.vimagox\\.huella\\.demo\\.DemoApp\\.recalculate\\(DemoApp\\.java:\\d+\\); a JFR recording"
                + " shows why: jcmd \\d+ JFR\\.start duration=60s filename=stall\\.jfr"));
        assertEquals("stall", recalculate.get(0).fields().get("kind"));
        assertEquals("app", recalculate.get(0).fields().get("owner"));

        assertEquals(3, report.failure().index());
        String refresh = report.results().get(2).notes().get(0).text();
        assertEquals(refresh, report.reason());
        assertTrue(refresh, refresh.startsWith("an exception no one caught, in the UI thread:"
                + " java.lang.IllegalStateException (message hidden)\n  at co.vimagox.huella.demo.DemoApp"));
        assertFalse("the message is hidden", report.toJson().contains("the list is gone"));
        assertTrue(report.toJson(), report.toJson().contains("\"findings\":[{\"kind\":\"exception\",\"where\":\"the UI"
                + " thread\",\"class\":\"java.lang.IllegalStateException\",\"frame\":\"co.vimagox.huella.demo.DemoApp."));
    }

    @Test
    public void exploringFindingsAreNotesOnlyAndAStallFailsOnlyOverTheLimit() throws Exception {
        diagnostics = Diagnostics.start(Diagnostics.options().exceptionsFail(false).maxStallMillis(300));
        Report report = Player.play(ScriptFormat.read("press menu \"Tools › Refresh\"\n"
                + "press menu \"Tools › Recalculate\"\n"), stage, Player.options().observer(diagnostics.observer()));
        assertEquals(Report.Status.PASSED, report.results().get(0).status());
        assertEquals("exception", report.results().get(0).notes().get(0).fields().get("kind"));
        assertEquals(2, report.failure().index());
        assertTrue(report.reason(), report.reason().startsWith("the UI thread was blocked "));
    }

    @Test
    public void theAppsHandlerFailsItsStepWithOrWithoutDiagnostics() throws Exception {
        diagnostics = Diagnostics.start();
        Report report = Player.play(ScriptFormat.read("press menu \"Tools › Export\"\n"), stage,
                Player.options().observer(diagnostics.observer()));
        print(report);
        assertTrue(report.reason(), report.reason().startsWith("the app's handler threw"
                + " java.lang.IllegalStateException (message hidden), at co.vimagox.huella.demo.DemoApp"));
        String note = report.results().get(0).notes().get(0).text();
        assertTrue(note, note.startsWith("an exception no one caught, in the UI thread:"
                + " java.lang.IllegalStateException (message hidden)\n  at co.vimagox.huella.demo.DemoApp"));
    }

    @Test
    public void messagesAreShownOnlyWhenAskedWithSecretsByName() throws Exception {
        diagnostics = Diagnostics.start(Diagnostics.options().messages(true));
        Report report = Player.play(ScriptFormat.read("press menu \"Tools › Refresh\"\n"), stage,
                Player.options().observer(diagnostics.observer()).variable("secret1", "list"));
        Note note = report.results().get(0).notes().get(0);
        assertTrue(note.text(), note.text().contains("java.lang.IllegalStateException: the ${secret1} is gone\n"));
        assertEquals("the ${secret1} is gone", note.fields().get("message"));
    }

    private static void print(Report report) {
        System.out.println("DIAGNOSTICS java " + System.getProperty("java.specification.version") + "\n" + report
                + report.toJson());
    }

    @Test
    public void aFailedTaskIsSeenOnlyWhenWatched() throws Exception {
        diagnostics = Diagnostics.start();
        Task<Void> task = new Task<Void>() {
            @Override
            protected Void call() {
                throw new IllegalArgumentException("bad row");
            }
        };
        diagnostics.watch(task);
        WaitForAsyncUtils.waitForFxEvents();
        new Thread(task).start();
        long until = System.currentTimeMillis() + 5000;
        while (diagnostics.findings().isEmpty() && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }
        Finding f = diagnostics.findings().get(0);
        assertEquals(Finding.Kind.EXCEPTION, f.kind());
        assertEquals("a background task", f.where());
        assertEquals("java.lang.IllegalArgumentException", f.type());
        assertEquals("bad row", f.message());
    }

    @Test
    public void aClosedWindowIsReleasedOrStillReachableOrNotChecked() throws Exception {
        assumeWindowsListed();
        diagnostics = Diagnostics.start();
        Report report = Player.play(ScriptFormat.read("press menu \"Tools › Settings…\"\n"
                + "press \"Close\" in \"Settings\"\n"
                + "expect window \"Settings\" is released\n"
                + "press menu \"Tools › Preferences…\"\n"
                + "press \"Close\" in \"Preferences\"\n"
                + "expect window \"Preferences\" is released\n"), stage,
                Player.options().observer(diagnostics.observer()));
        print(report);
        assertEquals(6, report.failure() == null ? 6 : report.failure().index());
        if (headlessKeepsWindows()) {
            assertTrue(report.toString(), report.passed());
            assertEquals(2, report.notChecked().size());
            assertTrue(report.results().get(2).notes().get(0).text().startsWith("not checked: this platform keeps"
                    + " closed windows"));
            return;
        }
        assertEquals(Report.Status.PASSED, report.results().get(2).status());
        assertTrue(report.results().get(2).notes().toString(),
                report.results().get(2).notes().get(0).text().matches("window \"Settings\" was released after \\d+"
                        + " collections?"));
        assertEquals("leak", report.results().get(2).notes().get(0).fields().get("kind"));
        assertEquals(6, report.failure().index());
        assertTrue(report.reason(), report.reason().matches("window \"Preferences\" is still reachable after \\d+"
                + " collections over [5-9]\\.\\d s\\. Something longer-lived points at it, .* A heap dump shows what"
                + " holds it: jcmd \\d+ GC\\.heap_dump preferences\\.hprof"));
    }

    @Test
    public void theCoreFindsDiagnosticsForAScriptThatExpectsAWindowReleased() throws Exception {
        assumeWindowsListed();
        Report report = Player.play(ScriptFormat.read("press menu \"Tools › Settings…\"\n"
                + "press \"Close\" in \"Settings\"\n"
                + "expect window \"Settings\" is released\n"), stage);
        assertTrue(report.toString(), report.passed());
        assertEquals(headlessKeepsWindows() ? Report.Status.NOT_CHECKED : Report.Status.PASSED,
                report.results().get(2).status());
    }

    @Test
    public void anythingWatchedByNameIsCheckedTheSameWay() throws Exception {
        diagnostics = Diagnostics.start();
        Object kept = new Object();
        diagnostics.watch(new Object(), "a model").watch(kept, "a controller");
        Release model = diagnostics.released("a model").get();
        assertEquals(model.toString(), Release.Status.RELEASED, model.status());
        Release controller = diagnostics.released("a controller").get();
        assertEquals(Release.Status.STILL_REACHABLE, controller.status());
        assertTrue(controller.toString(), controller.toString().matches("\"a controller\" is still reachable after"
                + " \\d+ collections over [5-9]\\.\\d s\\. .*"));
        assertEquals("still_reachable", controller.fields().get("status"));
        assertTrue(controller.toString(), controller.toString().contains(" GC.heap_dump a-controller.hprof"));
        assertNotNull(kept);
    }

    @Test
    public void closeLeavesAHandlerTheAppSetLaterAlone() throws Exception {
        diagnostics = Diagnostics.start();
        Thread.UncaughtExceptionHandler app = (t, e) -> { };
        Thread.setDefaultUncaughtExceptionHandler(app);
        diagnostics.close();
        assertEquals(app, Thread.getDefaultUncaughtExceptionHandler());
        Thread.setDefaultUncaughtExceptionHandler(defaultBefore);
        diagnostics = null;
    }
}
