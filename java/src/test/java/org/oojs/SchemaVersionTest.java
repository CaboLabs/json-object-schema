package org.oojs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Schema versioning: the schema's required {@code $version} (§4.7) and the
 * document's {@code $schema}/{@code $version} declaration (§8.14).
 */
class SchemaVersionTest extends TestHelpers {

    private static final String ID = "https://example.org/schemas/pets/1.2.3";

    private static Map<String, Object> schemaMap(Object version) {
        Map<String, Object> m = map(
                "$oojs", "1.0",
                "$id", ID,
                "title", "Pets",
                "types", map(
                        "Pet", map(
                                "properties", map("name", map("type", "string")),
                                "required", list("name")),
                        "Owner", map(
                                "properties", map(
                                        "name", map("type", "string"),
                                        "pet", map("type", "Pet")))));
        if (version != null) m.put("$version", version);
        return m;
    }

    private Registry registry = makeRegistry(schemaMap("1.2.3"));
    private Schema schema = registry.getSchema(ID);

    private List<ValidationError> validateOwner(Map<String, Object> doc) {
        return new Validator(registry).validate(doc, schema.types.get("Owner"), schema);
    }

    private static List<String> codes(List<ValidationError> errs) {
        return errs.stream().map(e -> e.code).collect(Collectors.toList());
    }

    private static List<String> paths(List<ValidationError> errs) {
        return errs.stream().map(e -> e.path).collect(Collectors.toList());
    }

    // -- schema $version (§4.7) ---------------------------------------------------

    @Test
    void schema_version_is_loaded() {
        assertEquals("1.2.3", schema.version);
    }

    @Test
    void schema_without_version_is_a_load_error() {
        SchemaError e = assertThrows(SchemaError.class, () -> new Registry().loadMap(schemaMap(null)));
        assertTrue(e.getMessage().contains("$version"), e.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "1.0", "1.0.0.0", "01.0.0", "1.00.0", "1.0.0-beta", "1.0.0+build", "v1.0.0", " 1.0.0", ""})
    void schema_version_must_be_strict_major_minor_patch(String version) {
        assertThrows(SchemaError.class, () -> new Registry().loadMap(schemaMap(version)));
    }

    @Test
    void schema_version_must_be_a_string() {
        assertThrows(SchemaError.class, () -> new Registry().loadMap(schemaMap(1)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.0.0", "0.1.0", "10.20.30"})
    void valid_schema_versions_load(String version) {
        assertEquals(version, new Registry().loadMap(schemaMap(version)).version);
    }

    @Test
    void reloading_same_id_and_version_is_idempotent() {
        assertSame(schema, registry.loadMap(schemaMap("1.2.3")));
    }

    @Test
    void same_id_with_another_version_is_a_load_error() {
        SchemaError e = assertThrows(SchemaError.class, () -> registry.loadMap(schemaMap("1.2.4")));
        assertTrue(e.getMessage().contains("different $id"), e.getMessage());
    }

    // -- document declaration (§8.14) ---------------------------------------------

    @Test
    void declared_document_is_valid() {
        assertEquals(List.of(), validateOwner(map("$schema", ID, "$version", "1.2.3", "_type", "Owner")));
    }

    @Test
    void declaration_is_not_an_additional_property_at_the_root() {
        // closed world (default): only the type's properties and the
        // discriminator are allowed besides the declaration
        assertEquals(List.of(), validateOwner(map("$schema", ID, "$version", "1.2.3", "_type", "Owner",
                "name", "Ann", "pet", map("name", "Rex"))));
    }

    @Test
    void missing_schema_declaration() {
        List<ValidationError> errs = validateOwner(map("$version", "1.2.3", "_type", "Owner"));
        assertEquals(List.of(ErrorCode.MISSING_SCHEMA), codes(errs));
        assertEquals(List.of(""), paths(errs));
    }

    @Test
    void missing_version_declaration() {
        List<ValidationError> errs = validateOwner(map("$schema", ID, "_type", "Owner"));
        assertEquals(List.of(ErrorCode.MISSING_VERSION), codes(errs));
        assertEquals(List.of(""), paths(errs));
    }

    @Test
    void missing_both_declarations() {
        assertEquals(List.of(ErrorCode.MISSING_SCHEMA, ErrorCode.MISSING_VERSION),
                codes(validateOwner(map("_type", "Owner"))));
    }

    @Test
    void schema_mismatch() {
        List<ValidationError> errs = validateOwner(map("$schema", "https://example.org/schemas/pets/1.2.2",
                "$version", "1.2.3", "_type", "Owner"));
        assertEquals(List.of(ErrorCode.SCHEMA_MISMATCH), codes(errs));
        assertEquals(List.of("/$schema"), paths(errs));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.2.2", "2.0.0", "1.2", "1.2.3-rc1", ""})
    void version_mismatch_or_malformed(String version) {
        List<ValidationError> errs = validateOwner(map("$schema", ID, "$version", version, "_type", "Owner"));
        assertEquals(List.of(ErrorCode.VERSION_MISMATCH), codes(errs));
        assertEquals(List.of("/$version"), paths(errs));
    }

    @Test
    void non_string_declarations_are_mismatches() {
        assertEquals(List.of(ErrorCode.SCHEMA_MISMATCH, ErrorCode.VERSION_MISMATCH),
                codes(validateOwner(map("$schema", 1, "$version", 123, "_type", "Owner"))));
    }

    @Test
    void declaration_errors_stop_validation_of_the_contents() {
        // the body is also invalid (unknown type, bad property), but it is not
        // validated against a schema version the document does not claim
        List<ValidationError> errs = validateOwner(map("$schema", ID, "$version", "9.9.9",
                "_type", "Nope", "name", 1));
        assertEquals(List.of(ErrorCode.VERSION_MISMATCH), codes(errs));
    }

    @Test
    void declaration_on_an_embedded_object_is_an_additional_property() {
        List<ValidationError> errs = validateOwner(map("$schema", ID, "$version", "1.2.3", "_type", "Owner",
                "pet", map("$version", "1.2.3", "name", "Rex")));
        assertEquals(List.of(ErrorCode.ADDITIONAL_PROPERTY), codes(errs));
        assertEquals(List.of("/pet/$version"), paths(errs));
    }

    @Test
    void non_object_root_reports_only_type_mismatch() {
        List<ValidationError> errs = new Validator(registry).validate(list(), schema.types.get("Owner"), schema);
        assertEquals(List.of(ErrorCode.TYPE_MISMATCH), codes(errs));
    }

    @Test
    void validate_json_checks_the_declaration() {
        String json = "{\"$schema\":\"" + ID + "\",\"$version\":\"1.2.3\",\"_type\":\"Owner\"}";
        assertEquals(List.of(), new Validator(registry).validateJson(json, "Owner", schema));
        assertEquals(List.of(ErrorCode.MISSING_SCHEMA, ErrorCode.MISSING_VERSION),
                codes(new Validator(registry).validateJson("{\"_type\":\"Owner\"}", "Owner", schema)));
    }

    // -- graph documents: declared once on the graph root -------------------------

    private List<ValidationError> validateGraph(Map<String, Object> graph) {
        return new Validator(registry).validateGraphDocument(graph, schema);
    }

    private static Map<String, Object> graphBody(Map<String, Object> head) {
        head.put("roots", list(map("$type", "Owner", "$id", "o1", "pet", map("$ref-id", "p1"))));
        head.put("objects", map("p1", map("$type", "Pet", "$id", "p1", "name", "Rex")));
        return head;
    }

    @Test
    void declared_graph_is_valid() {
        assertEquals(List.of(), validateGraph(graphBody(map("$oojs", "1.0", "$schema", ID, "$version", "1.2.3"))));
    }

    @Test
    void graph_missing_declaration() {
        List<ValidationError> errs = validateGraph(graphBody(map("$oojs", "1.0")));
        assertEquals(List.of(ErrorCode.MISSING_SCHEMA, ErrorCode.MISSING_VERSION), codes(errs));
        assertEquals(List.of("", ""), paths(errs));
    }

    @Test
    void graph_mismatch_stops_validation() {
        Map<String, Object> g = graphBody(map("$oojs", "1.0", "$schema", ID, "$version", "1.0.0"));
        ((List<Map<String, Object>>) (List<?>) g.get("roots")).get(0).put("$type", "Nope");
        List<ValidationError> errs = validateGraph(g);
        assertEquals(List.of(ErrorCode.VERSION_MISMATCH), codes(errs));
        assertEquals(List.of("/$version"), paths(errs));
    }

    @Test
    void graph_top_level_objects_do_not_carry_a_declaration() {
        Map<String, Object> g = graphBody(map("$oojs", "1.0", "$schema", ID, "$version", "1.2.3"));
        ((Map<String, Map<String, Object>>) (Map<?, ?>) g.get("objects")).get("p1").put("$version", "1.2.3");
        List<ValidationError> errs = validateGraph(g);
        assertEquals(List.of(ErrorCode.ADDITIONAL_PROPERTY), codes(errs));
        assertEquals(List.of("/objects/p1/$version"), paths(errs));
    }
}
