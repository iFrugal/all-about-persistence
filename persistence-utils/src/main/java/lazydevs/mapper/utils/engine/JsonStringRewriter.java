package lazydevs.mapper.utils.engine;

import freemarker.cache.TemplateLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lets templates that already escape with {@code ?json_string} run with automatic escaping, without escaping twice.
 * {@code ?json_string} is dropped from an interpolation, because its whole result is escaped anyway. Text outside
 * interpolations and string literals inside them are left alone. An interpolation that uses {@code ?no_esc} keeps its
 * own {@code ?json_string}, since nothing else escapes it.
 */
final class JsonStringRewriter {

    private static final String LITERAL = "\"(?:\\\\.|[^\"\\\\])*+\"|'(?:\\\\.|[^'\\\\])*+'";
    private static final Pattern INTERPOLATION = Pattern.compile("\\$\\{(?:[^{}\"']++|" + LITERAL + ")*+}", Pattern.DOTALL);
    private static final Pattern JSON_STRING = Pattern.compile("(" + LITERAL + ")|\\?\\s*json_string\\b", Pattern.DOTALL);
    private static final Pattern ESCAPE_BLOCK = Pattern.compile("<#escape\\s+(\\w+)\\s+as\\s+\\1\\s*\\?\\s*json_string\\s*>");

    private JsonStringRewriter() {
    }

    static String rewrite(String template) {
        if (!template.contains("json_string")) {
            return template;
        }
        String source = template;
        Matcher escapeBlock = ESCAPE_BLOCK.matcher(source);
        if (escapeBlock.find()) {
            source = escapeBlock.replaceAll("<#autoesc>").replace("</#escape>", "</#autoesc>");
        }
        return INTERPOLATION.matcher(source).replaceAll(match -> {
            String interpolation = match.group();
            return Matcher.quoteReplacement(interpolation.contains("no_esc")
                    ? interpolation : JSON_STRING.matcher(interpolation).replaceAll("$1"));
        });
    }

    /** Applies the same rewrite to templates that are included or imported. */
    static TemplateLoader wrap(TemplateLoader loader) {
        return new TemplateLoader() {
            @Override
            public Object findTemplateSource(String name) throws IOException {
                return loader.findTemplateSource(name);
            }

            @Override
            public long getLastModified(Object templateSource) {
                return loader.getLastModified(templateSource);
            }

            @Override
            public Reader getReader(Object templateSource, String encoding) throws IOException {
                StringWriter source = new StringWriter();
                try (Reader reader = loader.getReader(templateSource, encoding)) {
                    reader.transferTo(source);
                }
                return new StringReader(rewrite(source.toString()));
            }

            @Override
            public void closeTemplateSource(Object templateSource) throws IOException {
                loader.closeTemplateSource(templateSource);
            }
        };
    }
}
