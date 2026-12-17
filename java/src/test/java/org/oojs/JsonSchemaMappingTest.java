package org.oojs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The JSON Schema given as the example of §13.2 (OOJS to JSON Schema mapping, issue #28)
 * works as the specification says. The Java implementation has no emitter yet (#9), so the
 * example is read from the specification and validated with a JSON Schema 2020-12
 * validator, which keeps the specification and this test in step.
 */
class JsonSchemaMappingTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String DECLARATION = "\"$schema\": \"https://example.org/schema\", \"$version\": \"1.0.0\"";
    private static Schema schema;

    @BeforeAll
    static void loadExample() throws IOException {
        String spec = Files.readString(Path.of("..", "spec", "oojs-spec.md"));
        Matcher m = Pattern.compile("Example\\. `CodedText` extends `Text`:\\s*```json\\n(.*?)```", Pattern.DOTALL).matcher(spec);
        assertTrue(m.find(), "the example of §13.2 is not in the specification");
        schema = SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(m.group(1));
    }

    private static boolean valid(String instance) throws IOException {
        JsonNode node = MAPPER.readTree(instance);
        return schema.validate(node).isEmpty();
    }

    @Test
    void subtype_instance_with_inherited_and_own_properties_is_valid() throws IOException {
        assertTrue(valid("{" + DECLARATION + ", \"_type\": \"CodedText\", \"value\": \"a\", \"code\": \"1\"}"));
    }

    @Test
    void the_discriminator_of_the_supertype_is_not_a_subtype_instance() throws IOException {
        // the property "code" is not declared by Text, and the root is declared as CodedText only
        assertFalse(valid("{" + DECLARATION + ", \"_type\": \"Text\", \"value\": \"a\", \"code\": \"1\"}"));
    }

    @Test
    void required_property_of_the_supertype_applies_to_the_subtype() throws IOException {
        assertFalse(valid("{" + DECLARATION + ", \"_type\": \"CodedText\", \"code\": \"1\"}"));
    }

    @Test
    void undeclared_property_is_rejected_on_the_subtype() throws IOException {
        assertFalse(valid("{" + DECLARATION + ", \"_type\": \"CodedText\", \"value\": \"a\", \"code\": \"1\", \"x\": 1}"));
    }

    @Test
    void root_requires_the_discriminator_and_the_declaration() throws IOException {
        assertFalse(valid("{\"value\": \"a\", \"code\": \"1\"}"));
        assertFalse(valid("{\"_type\": \"CodedText\", \"value\": \"a\", \"code\": \"1\"}"));
    }

    @Test
    void subtype_discriminator_is_not_checked_against_the_supertype() throws IOException {
        // issue #28: with the previous mapping the const of Text also applied to CodedText
        // instances and rejected them whatever their properties
        assertTrue(valid("{" + DECLARATION + ", \"_type\": \"CodedText\", \"value\": \"\"}"));
    }
}
