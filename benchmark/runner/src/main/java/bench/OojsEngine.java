package bench;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.oojs.Registry;
import org.oojs.ValidationError;
import org.oojs.Validator;
import org.oojs.model.Schema;
import org.oojs.model.TypeDef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The OOJS Java implementation of this repository. */
final class OojsEngine implements Engine {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public String name() {
        return "OOJS Java";
    }

    public String language() {
        return "oojs";
    }

    public Compiled compile(String schemaText, String root) {
        Registry registry = new Registry();
        Schema schema = registry.loadJson(schemaText);
        Validator validator = new Validator(registry);
        TypeDef type = schema.types.get(root);
        return new Compiled() {
            @SuppressWarnings("unchecked")
            public Object parse(String json) throws Exception {
                Object doc = MAPPER.readValue(json, Object.class);
                if (doc instanceof Map) {
                    // The root of an OOJS document names its type (§8.2) and declares its schema and version (§8.14);
                    // JSON Schema has no equivalent. These three properties are the only difference in the data.
                    ((Map<String, Object>) doc).put("_type", root);
                    ((Map<String, Object>) doc).put(Validator.SCHEMA_KEY, schema.schemaId);
                    ((Map<String, Object>) doc).put(Validator.VERSION_KEY, schema.version);
                }
                return doc;
            }

            public List<Found> validate(Object parsed) {
                List<Found> out = new ArrayList<>();
                for (ValidationError e : validator.validate(parsed, type, schema)) {
                    String at = e.path;
                    Object missing = e.params.get("missingProperty");
                    if (missing != null) {
                        at = at + "/" + missing;
                    }
                    out.add(new Found(at, e.code));
                }
                return out;
            }
        };
    }
}
