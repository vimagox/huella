package co.vimagox.huella.format;

import co.vimagox.huella.Script;
import co.vimagox.huella.Step;
import co.vimagox.huella.Target;
import org.junit.Test;

import java.io.StringReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class ScriptFormatTest {

    // One step of every kind, and every form of target, value and option.
    private static Script everything() {
        Target weight = Target.text("Weight");
        return Script.builder()
                .language("es-MX")
                .about("app", "Huella demo")
                .about("reported-by", "a tester")
                .variable("weight", "12.5")
                .variable("food", "Pears")
                .step(Step.comment("Weigh pears and save them."))
                .step(Step.set(weight, "${weight}"))
                .step(Step.set(Target.id("name"), "Pears \"Conference\""))
                .step(Step.toggle(Target.role("checkbox", "Fresh"), true))
                .step(Step.toggle(Target.text("Fresh"), false))
                .step(Step.choose(Target.id("food"), "${food}"))
                .step(Step.choosePath(Target.index("tree", 1), "Food", "Fruit", "Pears"))
                .step(Step.slide(Target.text("Amount"), 7.5))
                .step(Step.slide(Target.text("Amount"), "${amount}"))
                .step(Step.select(Target.index("table", 1), "Apples", "Pears"))
                .step(Step.select(Target.index("table", 1)))
                .step(Step.open(Target.role("dialog", "Delete")))
                .step(Step.close(Target.role("dialog", "Delete")))
                .step(Step.key("Ctrl+S", null))
                .step(Step.key("Escape", Target.id("form", "name")))
                .step(Step.press(Target.role("button", "Save").in("Data")))
                .step(Step.waitFor(Target.id("status"), "visible").with("within", "5s"))
                .step(Step.expectShows(Target.id("status"), "Saved ${weight} kg"))
                .step(Step.expectIs(Target.text("Fresh"), "checked"))
                .step(Step.comment(""))
                .step(Step.press(Target.id("odd id")).with("by", "robot").with("note", "two words"))
                .build();
    }

    @Test
    public void everyStepKindIsWrittenAndReadBack() {
        Script script = everything();
        String text = ScriptFormat.write(script);
        Script back = ScriptFormat.read(text);
        assertEquals(text, ScriptFormat.write(back));
        assertEquals(script, back);
        for (Step.Kind kind : Step.Kind.values()) {
            boolean found = false;
            for (Step s : script.steps()) {
                found |= s.kind() == kind;
            }
            assertTrue(kind + " is in the test", found);
        }
        for (Step s : script.steps()) {
            assertEquals(s.toString(), s, ScriptFormat.readStep(s.toString()));
        }
    }

    @Test
    public void theWriterLinesUpTheColumns() {
        Script script = Script.builder()
                .variable("weight", "12.5")
                .step(Step.comment("Weigh and save."))
                .step(Step.set(Target.text("Weight"), "${weight}"))
                .step(Step.choosePath(Target.text("Food"), "Fruit", "Pears"))
                .step(Step.press(Target.role("button", "Save")))
                .step(Step.waitFor(Target.role("button", "Save"), "enabled"))
                .step(Step.expectShows(Target.text("Total"), "12 kg"))
                .build();
        assertEquals("huella 1\n"
                + "var weight = \"12.5\"\n"
                + "\n"
                + "# Weigh and save.\n"
                + "set     \"Weight\"       to ${weight}\n"
                + "choose  \"Food\"         path \"Fruit › Pears\"\n"
                + "press   button \"Save\"\n"
                + "wait    button \"Save\"  enabled\n"
                + "expect  \"Total\"        shows \"12 kg\"\n", ScriptFormat.write(script));
    }

    @Test
    public void handWrittenTextIsRead() throws Exception {
        String text = "﻿  # no header: format 1\r\n"
                + "\r\n"
                + "press\t\"Save\"\r\n"
                + "   set   #name to   \"Pears\"   within 2s\r\n"
                + "#tight\n"
                + "choose #a #b ${x}";
        Script s = ScriptFormat.read(new StringReader(text));
        assertEquals(1, s.version());
        assertNull(s.language());
        assertEquals(Arrays.asList(
                Step.comment("no header: format 1"),
                Step.press(Target.text("Save")),
                Step.set(Target.id("name"), "Pears").with("within", "2s"),
                Step.comment("tight"),
                Step.choose(Target.id("a", "b"), "${x}")), s.steps());
    }

    @Test
    public void quotingKeepsEveryCharacter() {
        String odd = "a \"quote\", a \\ backslash,\na new line,\ta tab, \r, $ and $${not a variable}, ñ ›";
        Step step = Step.set(Target.role("field", odd).in(odd), odd).with("note", odd);
        Step back = ScriptFormat.readStep(step.toString());
        assertEquals(step, back);
        assertEquals(odd, back.value());
        assertEquals(Collections.<String>emptySet(), Templates.names(back.value()));
        assertEquals(Step.set(Target.text(""), ""), ScriptFormat.readStep("set \"\" to \"\""));
        Script header = Script.builder().language("${not a variable}").about("app", "a \"b\"")
                .variable("v", "${x}").build();
        assertEquals(header, ScriptFormat.read(header.toString()));
    }

    @Test
    public void commentsKeepTheirPlace() {
        String text = "huella 1\n\n# one\npress \"A\"\n#  two, indented\n# \npress \"B\"\n# last\n";
        Script s = ScriptFormat.read(text);
        assertEquals(Arrays.asList(Step.comment("one"), Step.press(Target.text("A")), Step.comment(" two, indented"),
                Step.comment(""), Step.press(Target.text("B")), Step.comment("last")), s.steps());
        assertEquals(s, ScriptFormat.read(ScriptFormat.write(s)));
    }

    @Test
    public void variablesAreFoundAndResolved() {
        Script s = ScriptFormat.read("var weight = \"1\"\n"
                + "set \"Weight\" to ${weight}\n"
                + "press button \"${action}\" in \"${tab}\"\n"
                + "expect #total shows \"${weight} kg of ${food}, $${literal}\" within ${timeout}\n");
        assertEquals(new LinkedHashSet<>(Arrays.asList("weight", "action", "tab", "food", "timeout")),
                s.variablesUsed());
        assertEquals("1 kg of Pears, ${literal}", Templates.resolve(s.steps().get(2).value(),
                mapOf("weight", "1", "food", "Pears")));
        try {
            Templates.resolve("${missing}", Collections.<String, String>emptyMap());
            fail();
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("missing"));
        }
    }

    @Test
    public void targetsReadAsWritten() {
        for (String t : new String[]{"#weight", "#form #weight", "#\"odd id\"", "\"Weight\"", "button \"Save\"",
                "button 2", "button \"Save\" in \"Data\"", "#a in \"Form\"", "${what}", "list 3 in ${tab}"}) {
            assertEquals(t, ScriptFormat.write(ScriptFormat.readTarget(t)));
        }
        assertEquals(Target.id("form", "weight"), ScriptFormat.readTarget("#form   #weight"));
        assertEquals(Target.index("button", 2), ScriptFormat.readTarget("button 2"));
    }

    @Test
    public void choosePathSplitsItsParts() {
        Step s = ScriptFormat.readStep("choose tree 1 path \"Food › Fruit › Pears\"");
        assertEquals(Arrays.asList("Food", "Fruit", "Pears"), s.path());
    }

    @Test
    public void anErrorNamesItsLineAndWhatWasExpected() {
        error("set \"Weight\" \"12\"", 1, 14, "expected \"to\" after the target of set");
        error("huella 1\n\npress", 3, 6, "expected the target of press");
        error("jump \"A\"", 1, 1, "not a step: \"jump\"");
        error("comment \"A\"", 1, 1, "not a step");
        error("toggle \"Fresh\" yes", 1, 16, "expected on or off");
        error("toggle checkbox on", 1, 17, "expected the text (quoted) or the index (from 1) of the checkbox");
        error("wait \"A\" asleep", 1, 10, "expected a state to wait for");
        error("expect \"A\" is asleep", 1, 15, "expected a state");
        error("expect \"A\" equals \"B\"", 1, 12, "expected shows or is");
        error("select table 1 rows", 1, 20, "expected a row's key");
        error("select table 1 all", 1, 16, "expected rows or none");
        error("slide \"A\" to high", 1, 14, "expected the value to slide to");
        error("press \"A\" by", 1, 13, "expected a value for the option by");
        error("press \"A\" by robot by glass", 1, 20, "the option by is given twice");
        error("press \"A\" \"B\"", 1, 11, "expected the end of the press step, or an option's name");
        error("press \"A", 1, 7, "quoted text not closed");
        error("press \"A\\q\"", 1, 9, "an unknown escape \\q");
        error("press \"${a b}\"", 1, 7, "not a variable name: \"a b\"");
        error("press \"${open\"", 1, 7, "a variable not closed with }");
        error("press ${1x}", 1, 7, "not a variable name");
        error("press a$b", 1, 8, "a $ outside quotes");
        error("press #", 1, 7, "expected an id after #");
        error("press button 0", 1, 14, "expected the text (quoted) or the index");
        error("press \"A\"\nlanguage \"en\"", 2, 1, "\"language\" belongs to the header");
        error("huella 2", 1, 8, "written by a newer Huella (format 2)");
        error("huella one", 1, 8, "expected the format version");
        error("huella 1\nhuella 1", 2, 1, "the format version is given twice");
        error("var x = \"1\"\nvar x = \"2\"", 2, 5, "the variable x is declared twice");
        error("var x \"1\"", 1, 7, "expected \"=\"");
        error("about App \"x\"", 1, 7, "a lower-case word");
        error("language en", 1, 10, "expected the language");
        error("\"Save\"", 1, 1, "expected a step's keyword");
    }

    private static void error(String text, int line, int column, String reason) {
        try {
            ScriptFormat.read(text);
            fail("no error for: " + text);
        } catch (ScriptSyntaxException e) {
            assertEquals(text + " -> " + e.getMessage(), line, e.line());
            assertEquals(text + " -> " + e.getMessage(), column, e.column());
            assertTrue(text + " -> " + e.getMessage(), e.reason().contains(reason));
            assertTrue(e.getMessage().startsWith("line " + line + ", column " + column + ": "));
        }
    }

    private static java.util.Map<String, String> mapOf(String... kv) {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }
}
