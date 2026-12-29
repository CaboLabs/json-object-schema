package bench;

import org.everit.json.schema.Schema;
import org.everit.json.schema.ValidationException;
import org.everit.json.schema.loader.SchemaLoader;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** everit-org json-schema 1.14.6 (org.json), draft-07. */
final class EveritEngine implements Engine {

    private static final Pattern KEY = Pattern.compile("\\[(.*)] ");

    public String name() {
        return "everit 1.14.6";
    }

    public String language() {
        return "json-schema";
    }

    public Compiled compile(String schemaText, String root) {
        Schema schema = SchemaLoader.builder()
                .schemaJson(new JSONObject(new JSONTokener(schemaText)))
                .draftV7Support()
                .build().load().build();
        return new Compiled() {
            public Object parse(String json) {
                return new JSONTokener(json).nextValue();
            }

            public List<Found> validate(Object parsed) {
                List<Found> out = new ArrayList<>();
                try {
                    schema.validate(parsed);
                } catch (ValidationException e) {
                    collect(e, out);
                }
                return out;
            }
        };
    }

    private static void collect(ValidationException e, List<Found> out) {
        String at = e.getPointerToViolation().substring(1);
        String keyword = e.getKeyword() == null ? "schema" : e.getKeyword();
        if (keyword.equals("required") || keyword.equals("additionalProperties")) {
            Matcher m = KEY.matcher(e.getErrorMessage());
            if (m.find()) {
                at = at + "/" + m.group(1);
            }
        }
        out.add(new Found(at, keyword));
        for (ValidationException c : e.getCausingExceptions()) {
            collect(c, out);
        }
    }
}
