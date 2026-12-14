package co.vimagox.huella.control;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class JsonTest {

    @Test
    @SuppressWarnings("unchecked")
    public void readsWhatItWrites() {
        Map<String, Object> m = Json.object("s", "a \"q\" \\ \n\t\u0001 ñ ›", "n", 3L, "d", 2.5, "t", true,
                "z", null, "l", Arrays.asList(1L, "x", Json.object()));
        String text = Json.write(m);
        assertEquals(m, Json.parse(text));
        assertTrue(text, text.contains("\\u0001"));
        Map<String, Object> back = (Map<String, Object>) Json.parse(" { \"a\" : [ 1 , -2.5e1 , \"\\u00e9\\/\" ] } ");
        assertEquals(Arrays.asList(1L, -25.0, "é/"), back.get("a"));
        assertNull(((Map<String, Object>) Json.parse("{\"x\":null}")).get("x"));
        assertEquals("{\"r\":[1]}", Json.write(Json.object("r", new Json.Raw("[1]"))));
        assertEquals("[]", Json.write((List<Object>) Json.parse("[]")));
    }

    @Test
    public void saysWhereItIsNotJson() {
        for (String bad : new String[]{"{", "{\"a\" 1}", "[1,]", "\"open", "tru", "1 2", "{a:1}"}) {
            try {
                Json.parse(bad);
                fail(bad);
            } catch (IllegalArgumentException e) {
                assertTrue(e.getMessage(), e.getMessage().startsWith("not JSON: expected "));
            }
        }
    }
}
