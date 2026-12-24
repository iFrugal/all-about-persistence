package lazydevs.mapper.utils.engine;


import freemarker.cache.ClassTemplateLoader;
import freemarker.cache.MultiTemplateLoader;
import freemarker.cache.TemplateLoader;
import freemarker.core.TemplateClassResolver;
import freemarker.ext.util.WrapperTemplateModel;
import lazydevs.mapper.utils.SerDe;
import lazydevs.mapper.utils.file.FileUtils;
import freemarker.template.*;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.util.*;


public class TemplateEngine {

    private static final TemplateEngine INSTANCE = new TemplateEngine();

    public static TemplateEngine getInstance(){
        return INSTANCE;
    }
    private Configuration configuration;
    /** For templates that render JSON: every interpolated value is escaped, in included and imported templates too. */
    private Configuration jsonConfiguration;

    private TemplateEngine() {
        init();
    }

    private void init() {
        this.configuration = new Configuration(new Version(2, 3, 23));

        // Classpath templates take precedence over the working-directory "templates"
        // folder. The folder is resolved lazily on each lookup, so it is picked up even
        // when it is created after this singleton was initialised.
        ClassTemplateLoader classLoader = new ClassTemplateLoader(this.getClass(), "/templates");
        TemplateLoader fileLoader = new LazyDirectoryTemplateLoader(new File("templates"));
        this.configuration.setTemplateLoader(new MultiTemplateLoader(new TemplateLoader[]{classLoader, fileLoader}));

        this.configuration.setDefaultEncoding("UTF-8");
        this.configuration.setLocale(Locale.US);
        this.configuration.setNumberFormat("computer");
        this.configuration.setTemplateExceptionHandler(TemplateExceptionHandler.RETHROW_HANDLER);
        // Security: a query template is config, but config can reach this engine from an untrusted source (the
        // /read/register upload). Block ?new / ObjectConstructor / Execute so a template can never load a class or
        // run a command, and turn off the ?api built-in. Values still flow in as data, never as template source.
        this.configuration.setNewBuiltinClassResolver(TemplateClassResolver.SAFER_RESOLVER);
        this.configuration.setAPIBuiltinEnabled(false);

        this.jsonConfiguration = (Configuration) this.configuration.clone();
        this.jsonConfiguration.setOutputFormat(JsonOutputFormat.INSTANCE);
        this.jsonConfiguration.setAutoEscapingPolicy(Configuration.ENABLE_IF_SUPPORTED_AUTO_ESCAPING_POLICY);
        this.jsonConfiguration.setTemplateLoader(JsonStringRewriter.wrap(this.configuration.getTemplateLoader()));
    }

    public void loadScript(String scriptText){
        ScriptEngines.JAVASCRIPT.loadScript(scriptText);
    }

    public void loadScriptFromFile(String filePath){
        ScriptEngines.JAVASCRIPT.loadScriptFromFile(filePath);
    }

    public String generate(String templateSource, Map<String, Object> data) {
            StringWriter stringWriter = new StringWriter();
            generate(stringWriter, templateSource, data);
            return stringWriter.toString();
    }

    /**
     * Renders a template whose output is JSON, escaping every interpolated value as JSON string content. A value can
     * therefore never close the string it was placed in. {@code serde_serialize(value)} still inserts JSON as it is.
     * This also covers included and imported templates. An interpolation that already uses {@code ?json_string} is not
     * escaped twice.
     *
     * @see JsonOutputFormat
     */
    public String generateJson(String templateSource, Map<String, Object> data) {
        StringWriter stringWriter = new StringWriter();
        try {
            process(stringWriter, jsonTemplate("", templateSource), data, true);
        } catch (IOException e) {
            throw new RuntimeException("Exception when replacing values " + e.getMessage(), e);
        }
        return stringWriter.toString();
    }

    /**
     * Parses the template without processing it, so pure syntax errors (unclosed
     * directives, malformed expressions) surface without any data model. Unlike
     * {@link #generate}, a template referencing variables that are absent at parse
     * time is still valid here - only FreeMarker parse errors are reported.
     *
     * @throws IllegalArgumentException with FreeMarker's parse message (includes
     *         line/column) when the template source is not valid FreeMarker
     */
    public void validateSyntax(String templateSource) {
        try {
            new Template("syntax-validation", templateSource, this.configuration);
        } catch (IOException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    /** Like {@link #validateSyntax}, for templates that are rendered with {@link #generateJson}. */
    public void validateJsonSyntax(String templateSource) {
        try {
            jsonTemplate("syntax-validation", templateSource);
        } catch (IOException e) {
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    private Template jsonTemplate(String name, String templateSource) throws IOException {
        return new Template(name, JsonStringRewriter.rewrite(templateSource), this.jsonConfiguration);
    }

    public void generate(Writer writer, String templateSource, Map<String, Object> datapoints) {
        try {
            process(writer, new Template("", templateSource, this.configuration), datapoints, false);
        } catch (IOException e) {
            throw new RuntimeException("Exception when replacing values " + e.getMessage(), e);
        }
    }

    private void process(Writer writer, Template template, Map<String, Object> datapoints, boolean json) {
        try {
            Map<String, Object> data = new HashMap<>(datapoints);
            data.put("uuid", new Uuid());
            data.put("eval", new Eval());
            //data.put("evalObject", new EvalObject());
            //data.put("evalJson", new EvalObjectAsJson());
            data.put("file", new FileAsString());
            data.put("trim",new Trim());
            data.put("js", new JavaScript());
            data.put("serde_deserializeToMap", new TemplateMethodModelEx() {
                @Override
                public Object exec(List arguments) throws TemplateModelException {
                    if(arguments.size() != 1 ){
                        throw new IllegalArgumentException("Method 'serde_deserializeToMap' requires exactly 1 String input");
                    }
                    return SerDe.JSON.deserializeToMap(String.valueOf(arguments.get(0)));
                }
            });

            data.put("serde_serialize", new TemplateMethodModelEx() {
                @Override
                public Object exec(List arguments) throws TemplateModelException {
                    if(arguments.size() != 1 ){
                        throw new IllegalArgumentException("Method 'serde_serialize' requires exactly 1 Object");
                    }
                    Object obj = arguments.get(0);

                    // Unwrap FreeMarker's DefaultMapAdapter to get the actual Java object
                    if (obj instanceof WrapperTemplateModel) {
                        try {
                            obj = ((WrapperTemplateModel) obj).getWrappedObject();
                        } catch (Exception e) {
                            throw new TemplateModelException("Failed to unwrap object", e);
                        }
                    }
                    String serialized = SerDe.JSON.serialize(obj);
                    return json ? JsonOutputFormat.INSTANCE.fromMarkup(serialized) : serialized;
                }
            });

            template.process(data, writer);
        } catch (TemplateException | IOException e) {
            throw new RuntimeException("Exception when replacing values " + e.getMessage(), e);
        }
    }

    private static class Uuid implements TemplateMethodModelEx {
        @Override
        public Object exec(List arguments) throws TemplateModelException {
            return UUID.randomUUID().toString();
        }
    }


    private class JavaScript implements TemplateMethodModelEx{

        @Override
        public Object exec(List arguments){
            if(arguments.size() < 1 ){
                throw new IllegalArgumentException("Method 'js' requires at least 1 String input stating the functionName");
            }
            try {
                String functionName = ((SimpleScalar) arguments.get(0)).getAsString();
                arguments = new ArrayList(arguments);
                Object[] args = new Object[arguments.size() - 1];
                for(int i = 1; i < arguments.size(); i++){
                    args[i-1] = arguments.get(i);
                }
                return ScriptEngines.JAVASCRIPT.invokeFunction(functionName, args);
            } catch (Exception e) {
                throw new RuntimeException("Error while executing javascript function", e);
            }
        }
    }

    private class FileAsString implements TemplateMethodModelEx{

        @Override
        public Object exec(List arguments) throws TemplateModelException {
            if(arguments.size() != 1 ){
                throw new IllegalArgumentException("Method 'file' requires exactly 1 String input");
            }
            String filePath = null;
            try {
                filePath = ((SimpleScalar) arguments.get(0)).getAsString();
                return eval(FileUtils.readFileAsString(filePath));
            } catch (Exception e) {
                throw new RuntimeException("Error While reading file as string from filePath = "+ filePath, e);
            }
        }
    }

    private class Eval implements TemplateMethodModelEx {
        @Override
        public Object exec(List arguments) throws TemplateModelException {
            if(arguments.size() != 1 ){
                throw new IllegalArgumentException("Method 'eval' requires exactly 1 String input");
            }
            return eval(((SimpleScalar) arguments.get(0)).getAsString());
        }
    }

   /* private static class EvalObject implements TemplateMethodModelEx {
        @Override
        public Object exec(List arguments) throws TemplateModelException {
            if(arguments.size() != 1 ){
                throw new IllegalArgumentException("Method 'evalObject' requires exactly 1 String input");
            }
            return evalObject(((SimpleScalar) arguments.get(0)).getAsString());
        }
    }

    private static class EvalObjectAsJson implements TemplateMethodModelEx {
        @Override
        public Object exec(List arguments) throws TemplateModelException {
            if(arguments.size() != 1 ){
                throw new IllegalArgumentException("Method 'evalJson' requires exactly 1 String input");
            }
            return evalJson(((SimpleScalar) arguments.get(0)).getAsString());
        }
    }*/




    private String eval(String template){
        return generate(template, new HashMap<>());
    }

    /*private static Object evalObject(String expression){
        validateExpression(expression);
        String arr[] = expression.trim().replace("$", "").replace("{", "").replace("}", "").split("\\.");
        Map<String, Object> map = INSTANCE;
        for(int i = 0; i < arr.length; i++){
            if(i == arr.length -1){//last element
                return map.get(arr[i]);
            }else{
                map = (Map<String, Object>)map.get(arr[i]);
        }
        return null;
    }*/

    /*public static String evalJson(String expression){
        return JsonUtils.toJson((evalObject(expression)), true);
    }*/

    private static void validateExpression(String expression){
        //validate if it is in format ${[a-z.A-Z.0-9]}
    }



    private class Trim implements TemplateMethodModelEx {


        @Override
        public Object exec(List arguments) throws TemplateModelException {

            if(arguments.size() != 1){
                throw new IllegalArgumentException("Method 'Trim' requires exactly 1 String input");
            }
            return ((SimpleScalar) arguments.get(0)).getAsString().trim();
        }
    }
}
