package lazydevs.readeasy.it.escaping;

import lazydevs.readeasy.controller.ConfiguredReadController;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Request values stay values: they cannot rewrite the JSON query they are rendered into. */
@SpringBootTest(classes = QueryEscapingTest.HostApp.class,
        properties = "readeasy.queryFiles.esc[0]=classpath:readeasy-it/escaping-queries.yaml")
@ActiveProfiles("readeasy-it")
class QueryEscapingTest {

    @SpringBootApplication
    static class HostApp {
    }

    /** Closes the value, then repeats "nativeSQL": the last duplicate key wins when the JSON is parsed. */
    private static final String JSON_ATTACK = "x\"}], \"nativeSQL\": \"SELECT 99 AS id, 'injected' AS name WHERE 'x' = ?\", "
            + "\"params\": [{\"type\": \"STRING\", \"value\": \"x";
    private static final String YAML_ATTACK = "x\"}\nnativeSQL: \"SELECT 99 AS id, 'injected' AS name WHERE 'x' = ?\"\nz: {a: \"";

    @Autowired private ConfiguredReadController controller;
    @Autowired private JdbcTemplate jdbc;

    private List<Map<String, Object>> list(String queryId, String name) {
        return controller.findAll(queryId, new HashMap<>(Map.of("name", name)), null, null, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"esc.byName", "esc.byParamsName", "esc.byNameInFragment", "esc.byNameYaml"})
    void aValueCannotReplaceTheSql(String queryId) {
        assertEquals(List.of(), list(queryId, JSON_ATTACK));
        assertEquals(List.of(), list(queryId, YAML_ATTACK));
    }

    @ParameterizedTest
    @ValueSource(strings = {"esc.byName", "esc.byParamsName", "esc.byNameInFragment", "esc.byNameYaml"})
    void specialCharactersReachTheDatabaseUnchanged(String queryId) {
        int id = 100;
        for (String name : List.of("O\"Brien", "O'Brien", "back\\slash", "two\nlines", "tab\there", "<b>&amp;</b>", "Zoë 数 😀", "${1+1}")) {
            jdbc.update("INSERT INTO item (id, name) VALUES (?, ?)", id, name);
            assertEquals(List.of(Map.of("ID", id, "NAME", name)), list(queryId, name));
            jdbc.update("DELETE FROM item WHERE id = ?", id++);
        }
    }

    @Test
    void theSortColumnCannotAddFieldsToTheSortDocument() {
        String column = "name\": 1, \"$where\": \"evil";
        List<Map<String, Object>> rows = controller.findAll("esc.echoSort", new HashMap<>(), column, "desc", true);
        assertEquals("{\"name\\\": 1, \\\"$where\\\": \\\"evil\":-1}", rows.get(0).get("NAME"));
        rows = controller.findAll("esc.echoSort", new HashMap<>(), "name", "asc", true);
        assertEquals("{\"name\":1}", rows.get(0).get("NAME"));
    }
}
