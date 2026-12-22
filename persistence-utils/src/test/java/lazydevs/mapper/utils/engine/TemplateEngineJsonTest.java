package lazydevs.mapper.utils.engine;

import lazydevs.mapper.utils.SerDe;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TemplateEngineJsonTest {

    private static final String NASTY = "a\"b\\c\nd";

    private static Object render(String template, Object value) {
        return SerDe.JSON.deserializeToMap(TemplateEngine.getInstance().generateJson(template, Map.of("v", value))).get("x");
    }

    @Test
    void valuesAreEscapedWhereverTheyAreInterpolated() {
        assertEquals(NASTY, render("{\"x\": \"${v}\"}", NASTY));
        assertEquals("%" + NASTY + "%", render("{\"x\": \"${'%' + v + '%'}\"}", NASTY));
        assertEquals(NASTY, render("{\"x\": \"<#assign y>${v}</#assign>${y}\"}", NASTY));
    }

    @Test
    void numbersAndBooleansStillWorkUnquoted() {
        assertEquals(42, render("{\"x\": ${v}}", 42));
        assertEquals(true, render("{\"x\": ${v?c}}", true));
    }

    @Test
    void templatesThatAlreadyEscapeAreNotEscapedTwice() {
        assertEquals(NASTY, render("{\"x\": \"${v?json_string}\"}", NASTY));
        assertEquals(NASTY, render("{\"x\": \"${v?json_string?no_esc}\"}", NASTY));
    }

    @Test
    void serdeSerializeInsertsJson() {
        assertEquals(List.of("a", NASTY), render("{\"x\": ${serde_serialize(v)}}", List.of("a", NASTY)));
    }

    @Test
    void plainGenerateIsUnchanged() {
        assertEquals("a\"b", TemplateEngine.getInstance().generate("${v}", Map.of("v", "a\"b")));
    }
}
