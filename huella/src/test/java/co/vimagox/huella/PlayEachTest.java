package co.vimagox.huella;

import co.vimagox.huella.demo.DemoApp;
import co.vimagox.huella.format.ScriptFormat;
import javafx.scene.Scene;
import javafx.stage.Stage;
import org.junit.After;
import org.junit.Test;
import org.testfx.api.FxToolkit;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** One script, many rows: each row in a fresh demo app, a report per row. */
public class PlayEachTest {

    private final List<Stage> stages = new ArrayList<>();
    private final List<DemoApp> apps = new ArrayList<>();

    private static final String SCRIPT = "var weight = \"1\"\n"
            + "set #name to ${name}\n"
            + "set \"Weight\" to ${weight}\n"
            + "choose #food ${food}\n"
            + "press button \"Save\" in \"Form\"\n"
            + "expect #status shows \"Saved ${name}\"\n";

    // A fresh window for each row; the one before is closed.
    private final Callable<javafx.stage.Window> fresh = () -> {
        for (Stage s : stages) {
            s.close();
        }
        DemoApp app = new DemoApp();
        Stage stage = new Stage();
        stage.setTitle("Huella demo");
        stage.setScene(new Scene(app.build(), 720, 560));
        stage.show();
        stages.add(stage);
        apps.add(app);
        return stage;
    };

    @After
    public void close() throws Exception {
        WaitForAsyncUtils.asyncFx(() -> {
            for (Stage s : stages) {
                s.close();
            }
        }).get();
        FxToolkit.cleanupStages();
    }

    @Test
    public void aScriptRunsOncePerRowWithAReportPerRow() throws Exception {
        FxToolkit.registerPrimaryStage();
        Table table = Table.csv("name,food\n"
                + "Ana,Pears\n"
                + "Luis,Kiwis\n"
                + "\"${name}\",Plums\n");
        TableReport report = Player.playEach(ScriptFormat.read(SCRIPT), table, fresh,
                Player.options().timeout(300));
        assertFalse(report.passed());
        assertEquals(3, report.rows().size());
        assertTrue(report.rows().get(0).report().passed());
        assertEquals("a row's value is text, not another variable", "Saved ${name}",
                WaitForAsyncUtils.asyncFx(() -> apps.get(2).status.getText()).get());
        assertTrue(report.rows().get(2).report().passed());

        TableReport.Row failed = report.failures().get(0);
        assertEquals(2, failed.index());
        assertEquals("no item \"Kiwis\" in #food; items: [Apples, Pears, Plums]", failed.report().reason());
        assertEquals("ok   row 1 {name=Ana, food=Pears}\n"
                + "FAIL row 2 {name=Luis, food=Kiwis}: step 3: no item \"Kiwis\" in #food; items: [Apples, Pears, "
                + "Plums]\n"
                + "ok   row 3 {name=${name}, food=Plums}\n"
                + "2 of 3 rows passed\n", report.toString());
        assertTrue(report.toJson(), report.toJson().startsWith("{\"passed\":false,\"rows\":[{\"index\":1,"
                + "\"values\":{\"name\":\"Ana\",\"food\":\"Pears\"},\"report\":{\"passed\":true,"));
    }

    @Test
    public void theRowWinsOverTheOptionsAndTheScript() throws Exception {
        FxToolkit.registerPrimaryStage();
        TableReport report = Player.playEach(ScriptFormat.read(SCRIPT + "expect \"Weight\" shows \"7\"\n"),
                Table.columns("name", "weight").row("Ana", "7").build(), fresh,
                Player.options().variable("food", "Plums").variable("weight", "3"));
        assertTrue(report.toString(), report.passed());
    }

    @Test
    public void aVariableNobodyGivesIsAnErrorBeforeAnyRun() throws Exception {
        try {
            Player.playEach(ScriptFormat.read(SCRIPT), Table.columns("name").row("Ana").build(), fresh,
                    Player.options());
            fail();
        } catch (IllegalArgumentException e) {
            assertEquals("the script uses [food], which neither the table, the options nor the script gives",
                    e.getMessage());
        }
        assertTrue("nothing ran", stages.isEmpty());
    }
}
