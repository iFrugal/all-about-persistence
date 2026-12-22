package lazydevs.mapper.utils.engine;

import lazydevs.mapper.utils.SerDe;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

    @Test
    void includedFragmentsAreEscapedToo() {
        assertEquals(NASTY, render("{<#include \"json-fragment.ftl\">}", NASTY));
        assertEquals(NASTY, render("{\"x\": \"<#include \"json-fragment-escaped.ftl\">\"}", NASTY));
        assertEquals("a\"b", TemplateEngine.getInstance().generate("<#include \"json-fragment-plain.ftl\">", Map.of("v", "a\"b")));
    }

    @Test
    void literalTextIsNotRewritten() {
        assertEquals("?json_string", render("{\"x\": \"?json_string\"}", "unused"));
        assertEquals("?json_string", render("{\"x\": \"${'?json_string'}\"}", "unused"));
    }

    @Test
    void jsonStringKeepsWorkingInOlderForms() {
        assertEquals(NASTY, render("{\"x\": \"<#escape e as e?json_string>${v}</#escape>\"}", NASTY));
        assertEquals("x\"z", render("{\"x\": \"${v?json_string?replace('a', 'x')}\"}", "a\"z"));
        assertEquals(NASTY + NASTY, render("{\"x\": \"${v?json_string + v?json_string}\"}", NASTY));
        assertEquals("xyz", render("{\"x\": \"${v?json_string?replace('a', 'x')}\"}", "ayz"));
        assertEquals("none", render("{\"x\": \"${(missing!'none')?json_string}\"}", "unused"));
    }

    @Test
    void validationAcceptsWhatRenderingAccepts() {
        TemplateEngine.getInstance().validateJsonSyntax("{\"x\": ${v?no_esc}}");
        assertThrows(IllegalArgumentException.class,
                () -> TemplateEngine.getInstance().validateJsonSyntax("{\"x\": \"${v\"}"));
    }
}
