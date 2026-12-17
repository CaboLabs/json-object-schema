package bench;

import jakarta.json.Json;
import jakarta.json.JsonReader;
import jakarta.json.JsonArray;
import jakarta.json.JsonObject;
import jakarta.json.stream.JsonParserFactory;
import jakarta.json.stream.JsonParser;
import org.leadpony.justify.api.JsonSchema;
import org.leadpony.justify.api.JsonValidationService;
import org.leadpony.justify.api.Problem;
import org.leadpony.justify.api.SpecVersion;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

/** Justify 3.1.0 (leadpony) with the Joy JSON-P implementation, draft-07. */
final class JustifyEngine implements Engine {

    private static final JsonValidationService SERVICE = JsonValidationService.newInstance();
    private static final JsonParserFactory FACTORY = Json.createParserFactory(null);

    public String name() {
        return "Justify 3.1.0";
    }

    public String language() {
        return "json-schema";
    }

    public Compiled compile(String schemaText, String root) {
        JsonSchema schema = SERVICE.createSchemaReaderFactoryBuilder()
                .withDefaultSpecVersion(SpecVersion.DRAFT_07).build()
                .createSchemaReader(new StringReader(schemaText)).read();
        return new Compiled() {
            public Object parse(String json) {
                try (JsonReader reader = Json.createReader(new StringReader(json))) {
                    return reader.read();
                }
            }

            public List<Found> validate(Object parsed) {
                List<Found> out = new ArrayList<>();
                // The validation is done while the events of the already parsed document are read.
                JsonParser source = parsed instanceof JsonObject o ? FACTORY.createParser(o) : FACTORY.createParser((JsonArray) parsed);
                try (JsonParser parser = SERVICE.createParser(source, schema,
                        problems -> problems.forEach(p -> collect(p, out)))) {
                    while (parser.hasNext()) {
                        parser.next();
                    }
                }
                return out;
            }
        };
    }

    private static void collect(Problem p, List<Found> out) {
        String at = p.getPointer();
        String keyword = p.getKeyword() == null ? "schema" : p.getKeyword();
        if (keyword.equals("required")) {
            Object missing = p.parametersAsMap().get("required");
            if (missing != null) {
                at = at + "/" + missing;
            }
        }
        out.add(new Found(at, keyword));
        for (int i = 0; i < p.countBranches(); i++) {
            p.getBranch(i).forEach(b -> collect(b, out));
        }
    }
}
