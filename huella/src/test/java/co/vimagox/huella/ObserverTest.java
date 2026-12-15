package co.vimagox.huella;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.ScriptFormat;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Observers: notes on each step, and the expectations the core leaves to them. */
public class ObserverTest {

    private Stage stage;

    /** Notes every step, and answers "released" as told. */
    static final class Noting implements Observer {
        final List<String> seen = new ArrayList<>();
        Answer answer;

        @Override
        public void before(int index, Step step) {
            seen.add("before " + index);
        }

        @Override
        public List<Note> after(int index, Step step, boolean passed) {
            seen.add("after " + index + (passed ? " passed" : " failed"));
            return Collections.singletonList(Note.of("noted " + index));
        }

        @Override
        public Set<String> states() {
            return Collections.singleton("released");
        }

        @Override
        public CompletableFuture<Answer> expect(Target target, String state) {
            // answered later, off the UI thread, as a slow check would be
            return CompletableFuture.supplyAsync(() -> answer);
        }
    }

    @Before
    public void show() throws Exception {
        FxToolkit.registerPrimaryStage();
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
        WaitForAsyncUtils.asyncFx(() -> stage.close()).get();
        FxToolkit.cleanupStages();
    }

    @Test
    public void notesGoUnderTheirStepInTextAndJson() throws Exception {
        Noting n = new Noting();
        Report report = Player.play(ScriptFormat.read("set #name to \"Ana\"\npress button \"Save\" in \"Form\"\n"),
                stage, Player.options().observer(n));
        assertTrue(report.toString(), report.passed());
        assertEquals("[before 1, after 1 passed, before 2, after 2 passed]", n.seen.toString());
        assertEquals("[noted 2]", report.results().get(1).notes().toString());
        assertEquals("ok     1  set #name to \"Ana\"\n"
                + "           noted 1\n"
                + "ok     2  press button \"Save\" in \"Form\"\n"
                + "           noted 2\n"
                + "passed\n", report.toString());
        assertTrue(report.toJson(), report.toJson().contains("\"status\":\"passed\",\"millis\":"));
        assertTrue(report.toJson(), report.toJson().contains(",\"notes\":[\"noted 1\"]}"));
    }

    @Test
    public void anObserverAnswersAnExpectationHoldsFailsOrNotChecked() throws Exception {
        String script = "close window \"Huella demo\"\nexpect window \"Huella demo\" is released\n";
        Noting n = new Noting();
        n.answer = Observer.Answer.holds("released after 2 collections");
        Report held = Player.play(ScriptFormat.read(script), stage, Player.options().observer(n));
        assertTrue(held.toString(), held.passed());
        assertEquals(Report.Status.PASSED, held.results().get(1).status());
        assertEquals("[released after 2 collections, noted 2]", held.results().get(1).notes().toString());

        show();
        n.answer = Observer.Answer.fails("window \"Huella demo\" is still reachable");
        Report failed = Player.play(ScriptFormat.read(script), stage, Player.options().observer(n));
        assertFalse(failed.passed());
        assertEquals("window \"Huella demo\" is still reachable", failed.reason());
        assertEquals("[noted 2]", failed.results().get(1).notes().toString());

        show();
        n.answer = Observer.Answer.notChecked("this platform keeps closed windows");
        Report unchecked = Player.play(ScriptFormat.read(script), stage, Player.options().observer(n));
        assertTrue("not checked does not fail the run", unchecked.passed());
        assertEquals(Report.Status.NOT_CHECKED, unchecked.results().get(1).status());
        assertEquals(1, unchecked.notChecked().size());
        assertTrue(unchecked.toString(), unchecked.toString().contains("n/c    2  expect window \"Huella demo\" is"
                + " released\n           this platform keeps closed windows\n"));
        assertTrue(unchecked.toString(), unchecked.toString().endsWith("passed, 1 not checked\n"));
        assertTrue(unchecked.toJson(), unchecked.toJson().contains("\"notChecked\":1"));
        assertTrue(unchecked.toJson(), unchecked.toJson().contains("\"status\":\"not_checked\""));
    }

    @Test
    public void aFailingNoteFailsAStepThatPassedAndFindingsGoInTheJson() throws Exception {
        Observer failing = new Observer() {
            @Override
            public List<Note> after(int index, Step step, boolean passed) {
                Map<String, Object> fields = new LinkedHashMap<>();
                fields.put("kind", "exception");
                fields.put("step", index);
                return Collections.singletonList(index == 1 ? Note.failing("it broke", fields)
                        : Note.of("fine", fields));
            }
        };
        Report report = Player.play(ScriptFormat.read("set #name to \"Ana\"\nset #name to \"Luis\"\n"), stage,
                Player.options().observer(failing));
        assertEquals(1, report.failure().index());
        assertEquals("it broke", report.reason());
        assertEquals(Report.Status.NOT_RUN, report.results().get(1).status());
        assertTrue(report.toJson(), report.toJson().contains("\"notes\":[\"it broke\"],\"findings\":[{\"kind\":"
                + "\"exception\",\"step\":1}]}"));
    }

    @Test
    public void anExceptionFromTheAppsHandlerFailsTheStepAndReachesTheUiThreadsHandler() throws Exception {
        List<Throwable> told = new ArrayList<>();
        Thread ui = WaitForAsyncUtils.asyncFx(Thread::currentThread).get();
        Thread.UncaughtExceptionHandler before = ui.getUncaughtExceptionHandler();
        ui.setUncaughtExceptionHandler((t, e) -> told.add(e));
        try {
            Report report = Player.play(ScriptFormat.read("press menu \"Tools › Export\"\n"), stage);
            assertFalse(report.passed());
            assertTrue(report.reason(), report.reason().matches("the app's handler threw"
                    + " java\\.lang\\.IllegalStateException \\(message hidden\\), at"
                    + " co\\.vimagox\\.huella\\.demo\\.DemoApp\\.lambda\\$tools\\$\\d+\\(DemoApp\\.java:\\d+\\)"));
            assertEquals(1, told.size());
            assertEquals("no folder to export to", told.get(0).getMessage());
        } finally {
            ui.setUncaughtExceptionHandler(before);
        }
    }

    @Test
    public void anObserverOnTheClassPathIsMadeOnlyForAScriptThatNeedsIt() throws Exception {
        int before = FoundObserver.made;
        Player.play(ScriptFormat.read("set #name to \"Ana\"\n"), stage);
        assertEquals("no script asked for it", before, FoundObserver.made);

        Report report = Player.play(ScriptFormat.read("close window \"Huella demo\"\n"
                + "expect window \"Huella demo\" is released\n"), stage);
        assertEquals(before + 1, FoundObserver.made);
        assertEquals(Report.Status.NOT_CHECKED, report.results().get(1).status());
        assertEquals("[window \"Huella demo\" was not followed: found on the class path]",
                report.results().get(1).notes().toString());
    }
}
