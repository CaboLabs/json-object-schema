package org.oojs;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The path of an error is built from one buffer that is extended on the way down and shortened on the way up
 * (issue #50). Errors after valid siblings, in several arrays and objects, must still have their own exact path.
 */
class ErrorPathTrailTest {

    private static final String SCHEMA = "{\"$oojs\":\"1.0\",\"$id\":\"https://example.org/trail\",\"$version\":\"1.0.0\","
            + "\"types\":{\"Item\":{\"properties\":{\"code\":{\"type\":\"string\",\"minLength\":2},"
            + "\"tags\":{\"type\":\"array\",\"items\":{\"type\":\"integer\"}}}},"
            + "\"Doc\":{\"properties\":{\"name\":{\"type\":\"string\",\"minLength\":2},"
            + "\"items\":{\"type\":\"array\",\"items\":{\"type\":\"Item\"}},"
            + "\"nested\":{\"type\":\"Item\"}}}}}";

    @SuppressWarnings("unchecked")
    private static List<String> paths(String json) throws Exception {
        Registry registry = new Registry();
        Schema schema = registry.loadJson(SCHEMA);
        Map<String, Object> doc = new ObjectMapper().readValue(json.replace('\'', '"'), Map.class);
        doc.put(Validator.SCHEMA_KEY, schema.schemaId);
        doc.put(Validator.VERSION_KEY, schema.version);
        return new Validator(registry).validate(doc, schema.types.get("Doc"), schema).stream()
                .map(e -> e.path + " " + e.code).sorted().collect(Collectors.toList());
    }

    @Test void errors_after_valid_siblings_have_their_own_path() throws Exception {
        assertEquals(List.of(
                "/items/0/code STRING_TOO_SHORT",
                "/items/1/code STRING_TOO_SHORT",
                "/items/1/tags/2 TYPE_MISMATCH",
                "/name STRING_TOO_SHORT"),
            paths("{'_type':'Doc','items':[{'code':'x','tags':[1,2]},{'code':'y','tags':[1,2,'z']},{'code':'ok'}],'name':'n'}"));
    }

    @Test void additional_keys_with_slash_and_tilde_are_escaped_and_the_path_is_restored() throws Exception {
        assertEquals(List.of(
                "/items/0/c~0d ADDITIONAL_PROPERTY",
                "/name STRING_TOO_SHORT",
                "/nested/a~1b ADDITIONAL_PROPERTY",
                "/x~1y ADDITIONAL_PROPERTY"),
            paths("{'_type':'Doc','items':[{'code':'ok','c~d':1}],'nested':{'a/b':1},'x/y':1,'name':'n'}"));
    }

    @Test void discriminator_errors_are_at_the_discriminator_path() throws Exception {
        assertEquals(List.of("/items/1/_type UNKNOWN_TYPE", "/name STRING_TOO_SHORT"),
            paths("{'_type':'Doc','items':[{'code':'ok'},{'_type':'Nope'}],'name':'n'}"));
    }
}
