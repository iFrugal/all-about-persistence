package lazydevs.mapper.utils.engine;

import com.fasterxml.jackson.core.io.JsonStringEncoder;
import freemarker.core.CommonMarkupOutputFormat;
import freemarker.core.CommonTemplateMarkupOutputModel;
import freemarker.template.TemplateModelException;

import java.io.IOException;
import java.io.Writer;

/**
 * A FreeMarker output format for templates that render JSON. Every <code>${value}</code> is escaped as the content of
 * a JSON string, so a value holding a double quote, a backslash or a line break stays inside the string the template
 * put it in and cannot add or replace fields.
 *
 * <p>FreeMarker's own {@code JSONOutputFormat} does not auto-escape, which is why this one exists. To insert a value
 * that already is JSON, use {@code serde_serialize(value)} or <code>${value?no_esc}</code>.</p>
 */
public final class JsonOutputFormat extends CommonMarkupOutputFormat<JsonOutputFormat.Json> {

    public static final JsonOutputFormat INSTANCE = new JsonOutputFormat();

    private JsonOutputFormat() {
    }

    /** Text that is already JSON (markup) or still has to be escaped (plain text). */
    public static final class Json extends CommonTemplateMarkupOutputModel<Json> {
        private Json(String plainText, String json) {
            super(plainText, json);
        }

        @Override
        public JsonOutputFormat getOutputFormat() {
            return INSTANCE;
        }
    }

    @Override
    public String getName() {
        return "EscapedJSON";
    }

    @Override
    public String getMimeType() {
        return "application/json";
    }

    @Override
    public void output(String textToEsc, Writer out) throws IOException, TemplateModelException {
        out.write(escapePlainText(textToEsc));
    }

    @Override
    public String escapePlainText(String plainTextContent) {
        return new String(JsonStringEncoder.getInstance().quoteAsString(plainTextContent));
    }

    @Override
    public boolean isLegacyBuiltInBypassed(String builtInName) {
        return false;
    }

    @Override
    protected Json newTemplateMarkupOutputModel(String plainTextContent, String markupContent) {
        return new Json(plainTextContent, markupContent);
    }
}
