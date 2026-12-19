package org.oojs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The meta-schema ({@code spec/oojs-1.0-meta-schema.json}) accepts the schemas of the
 * repository and rejects the malformed property definitions of
 * {@code conformance/meta-schema/}.
 */
class MetaSchemaTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Path ROOT = Path.of("..");

    private static Schema metaSchema() throws IOException {
        String text = Files.readString(ROOT.resolve("spec/oojs-1.0-meta-schema.json"));
        return SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_2020_12).getSchema(text);
    }

    private static List<String> errors(Schema meta, JsonNode document) {
        return meta.validate(document).stream().map(Error::toString).collect(Collectors.toList());
    }

    @TestFactory
    List<DynamicTest> examples_are_valid_schemas() throws IOException {
        Schema meta = metaSchema();
        List<Path> files;
        try (Stream<Path> paths = Files.walk(ROOT.resolve("examples"))) {
            files = paths.filter(p -> p.toString().endsWith(".oojs.json")).sorted().collect(Collectors.toList());
        }
        assertFalse(files.isEmpty());
        List<DynamicTest> tests = new ArrayList<>();
        for (Path file : files) {
            tests.add(DynamicTest.dynamicTest(file.getFileName().toString(), () ->
                    assertEquals(List.of(), errors(meta, MAPPER.readTree(file.toFile())))));
        }
        return tests;
    }

    @TestFactory
    List<DynamicTest> conformance_schemas_that_load_are_valid_schemas() throws IOException {
        Schema meta = metaSchema();
        List<Path> files;
        try (Stream<Path> paths = Files.walk(ROOT.resolve("conformance"))) {
            files = paths.filter(p -> p.toString().endsWith(".json"))
                    .filter(p -> !ROOT.resolve("conformance").relativize(p).startsWith("meta-schema"))
                    .sorted().collect(Collectors.toList());
        }
        List<DynamicTest> tests = new ArrayList<>();
        for (Path file : files) {
            for (JsonNode group : MAPPER.readTree(file.toFile())) {
                if (group.path("loadError").asBoolean(false)) continue;
                List<JsonNode> schemas = new ArrayList<>();
                if (group.has("schema")) schemas.add(group.get("schema"));
                if (group.has("schemaFiles")) group.get("schemaFiles").forEach(schemas::add);
                String name = ROOT.resolve("conformance").relativize(file) + ": " + group.get("description").asText();
                tests.add(DynamicTest.dynamicTest(name, () -> {
                    for (JsonNode schema : schemas) assertEquals(List.of(), errors(meta, schema));
                }));
            }
        }
        assertFalse(tests.isEmpty());
        return tests;
    }

    @TestFactory
    List<DynamicTest> property_definitions() throws IOException {
        Schema meta = metaSchema();
        JsonNode cases = MAPPER.readTree(ROOT.resolve("conformance/meta-schema/property-definitions.json").toFile());
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode c : cases) {
            tests.add(DynamicTest.dynamicTest(c.get("description").asText(), () -> {
                ObjectNode a = MAPPER.createObjectNode();
                a.putObject("properties").set("p", c.get("property"));
                ObjectNode document = MAPPER.createObjectNode();
                document.put("$oojs", "1.0").put("$id", "https://example.org/x").put("$version", "1.0.0");
                document.putObject("types").set("A", a);
                List<String> found = errors(meta, document);
                if (c.get("valid").asBoolean()) assertEquals(List.of(), found);
                else assertFalse(found.isEmpty(), "the meta-schema accepted " + c.get("property"));
            }));
        }
        return tests;
    }

    @Test void meta_schema_is_itself_valid_json_schema() throws IOException {
        assertNotNull(metaSchema());
    }
}
