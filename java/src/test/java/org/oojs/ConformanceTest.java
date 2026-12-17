package org.oojs;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.oojs.model.Schema;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Runs the language-independent conformance fixtures in {@code /conformance}. */
class ConformanceTest {

    private static final Path ROOT = Path.of("..", "conformance");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TestFactory
    List<DynamicNode> conformance() throws IOException {
        List<Path> files;
        try (Stream<Path> paths = Files.walk(ROOT)) {
            // meta-schema/ holds fixtures for the meta-schema, run by MetaSchemaTest
            files = paths.filter(p -> p.toString().endsWith(".json"))
                    .filter(p -> !ROOT.relativize(p).startsWith("meta-schema"))
                    .sorted().collect(Collectors.toList());
        }
        assertFalse(files.isEmpty(), "no conformance fixtures found in " + ROOT.toAbsolutePath());
        List<DynamicNode> nodes = new ArrayList<>();
        for (Path file : files) {
            List<DynamicNode> groups = new ArrayList<>();
            for (Object group : MAPPER.readValue(file.toFile(), List.class)) {
                groups.add(group((Map<?, ?>) group));
            }
            nodes.add(DynamicContainer.dynamicContainer(ROOT.relativize(file).toString(), groups));
        }
        return nodes;
    }

    private DynamicNode group(Map<?, ?> group) {
        String description = (String) group.get("description");
        if (Boolean.TRUE.equals(group.get("loadError"))) {
            return DynamicTest.dynamicTest(description,
                    () -> assertThrows(SchemaError.class, () -> load(new Registry(), group)));
        }
        List<DynamicNode> tests = new ArrayList<>();
        for (Object test : (List<?>) group.get("tests")) {
            Map<?, ?> t = (Map<?, ?>) test;
            tests.add(DynamicTest.dynamicTest((String) t.get("description"), () -> run(group, t)));
        }
        return DynamicContainer.dynamicContainer(description, tests);
    }

    @SuppressWarnings("unchecked")
    private Schema load(Registry registry, Map<?, ?> group) {
        if (group.containsKey("schemaFiles")) {
            return registry.loadMaps((Collection<Map<String, Object>>) group.get("schemaFiles"));
        }
        return registry.loadMap((Map<String, Object>) group.get("schema"));
    }

    @SuppressWarnings("unchecked")
    private void run(Map<?, ?> group, Map<?, ?> test) {
        Registry registry = new Registry();
        Schema schema = load(registry, group);
        Validator validator = new Validator(registry);
        List<ValidationError> errors = test.containsKey("graph")
                ? validator.validateGraphDocument((Map<String, Object>) test.get("graph"), schema)
                : validator.validate(test.get("instance"), registry.resolveType((String) test.get("type"), schema), schema);

        List<String> expected = ((List<Map<String, String>>) test.get("errors")).stream()
                .map(e -> e.get("code") + " at '" + e.get("path") + "'").sorted().collect(Collectors.toList());
        List<String> actual = errors.stream()
                .map(e -> e.code + " at '" + e.path + "'").sorted().collect(Collectors.toList());
        assertEquals(expected, actual);
    }
}
