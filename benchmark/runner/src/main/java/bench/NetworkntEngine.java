package bench;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;

import java.util.ArrayList;
import java.util.List;

/** networknt json-schema-validator 2.0.8, draft-07. */
final class NetworkntEngine implements Engine {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public String name() {
        return "networknt 2.0.8";
    }

    public String language() {
        return "json-schema";
    }

    public Compiled compile(String schemaText, String root) {
        Schema schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7).getSchema(schemaText);
        return new Compiled() {
            public Object parse(String json) throws Exception {
                return MAPPER.readTree(json);
            }

            public List<Found> validate(Object parsed) {
                List<Found> out = new ArrayList<>();
                for (Error e : schema.validate((JsonNode) parsed)) {
                    String at = e.getInstanceLocation().toString();
                    String keyword = e.getKeyword();
                    if (keyword.equals("required") || keyword.equals("additionalProperties")) {
                        at = at + "/" + e.getArguments()[0];
                    }
                    out.add(new Found(at, keyword));
                }
                return out;
            }
        };
    }
}
