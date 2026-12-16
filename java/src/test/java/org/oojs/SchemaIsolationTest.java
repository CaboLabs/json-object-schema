package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Schemas loaded in the same registry are isolated: validating against a schema only
 * sees the types of that schema. Loading another schema
 * must not change what is valid for the first one.
 */
class SchemaIsolationTest extends TestHelpers {

    private static final String ID = "https://example.org/schemas/rm";
    private static final String OTHER_ID = "https://example.org/schemas/other";

    /** ELEMENT.value is an abstract DATA_VALUE; ELEMENT.code is a CODE, concrete with no subtypes. */
    private static Map<String, Object> rm(String id, String version) {
        return map(
                "$oojs", "1.0", "$version", version, "$id", id,
                "types", map(
                        "ELEMENT", map("properties", map(
                                "value", map("type", "DATA_VALUE"),
                                "code", map("type", "CODE"))),
                        "DATA_VALUE", map("abstract", true),
                        "DV_TEXT", map("extends", "DATA_VALUE"),
                        "CODE", map("properties", map("id", map("type", "string")))));
    }

    /** Another schema: the types of rm plus one more subtype of one of them. */
    private static Map<String, Object> extended(String name, String supertype) {
        Map<String, Object> schema = rm(OTHER_ID, "2.0.0");
        @SuppressWarnings("unchecked")
        Map<String, Object> types = (Map<String, Object>) schema.get("types");
        types.put(name, map("extends", supertype));
        return schema;
    }

    private static List<ValidationError> validate(Registry registry, Map<String, Object> instance) {
        Schema schema = registry.getSchema(ID);
        instance.put("$schema", ID);
        instance.put("$version", "1.0.0");
        return new Validator(registry).validate(instance, schema.types.get("ELEMENT"), schema);
    }

    @Test void subtype_from_another_schema_is_not_accepted() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), extended("DV_FOREIGN", "DATA_VALUE"));

        List<ValidationError> errors = validate(registry,
                map("_type", "ELEMENT", "value", map("_type", "DV_FOREIGN")));

        assertFalse(errors.isEmpty(), "a type defined outside the validated schema was accepted");
    }

    @Test void subtype_from_another_schema_does_not_make_the_discriminator_required() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertEquals(List.of(), validate(registry, map("_type", "ELEMENT", "code", map("id", "a"))),
                "valid before the other schema is loaded");

        registry.loadMap(extended("SPECIAL_CODE", "CODE"));

        assertEquals(List.of(), validate(registry, map("_type", "ELEMENT", "code", map("id", "a"))),
                "must still be valid after the other schema is loaded");
    }

    @Test void unrelated_schemas_can_define_the_same_type_name() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertDoesNotThrow(() -> registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "types", map("ELEMENT", map("properties", map("atomic_number", map("type", "integer")))))));
    }

    @Test void two_versions_of_the_same_schema_can_be_loaded_together() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertDoesNotThrow(() -> registry.loadMap(rm(ID + "/2.0.0", "2.0.0")));
    }

    @Test void type_of_another_schema_cannot_be_referenced() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertThrows(SchemaError.class, () -> registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "types", map("Form", map("properties", map("element", map("type", "ELEMENT")))))));
    }

    @Test void a_schema_that_fails_to_load_is_not_left_in_the_registry() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertThrows(SchemaError.class, () -> registry.loadMap(extended("BROKEN", "MISSING")));
        assertNull(registry.getSchema(OTHER_ID));
        assertDoesNotThrow(() -> registry.loadMap(extended("DV_FIXED", "DATA_VALUE")));
    }

    // -- graph documents ----------------------------------------------------------

    @Test void graph_object_with_a_type_from_another_schema_is_unknown() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), extended("DV_FOREIGN", "DATA_VALUE"));
        Map<String, Object> graph = map("$oojs", "1.0", "$schema", ID, "$version", "1.0.0",
                "roots", list(map("$id", "a", "$type", "DV_FOREIGN")));
        List<ValidationError> errors = new Validator(registry).validateGraphDocument(graph, registry.getSchema(ID));
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.UNKNOWN_TYPE, errors.get(0).code);
        assertEquals("/roots/0/$type", errors.get(0).path);
    }

    @Test void reference_to_a_graph_object_with_a_type_from_another_schema_is_unknown() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), extended("DV_FOREIGN", "DATA_VALUE"));
        Map<String, Object> graph = map("$oojs", "1.0", "$schema", ID, "$version", "1.0.0",
                "roots", list(map("$id", "e", "$type", "ELEMENT", "value", map("$ref-id", "v"))),
                "objects", map("v", map("$id", "v", "$type", "DV_FOREIGN")));
        List<ValidationError> errors = new Validator(registry).validateGraphDocument(graph, registry.getSchema(ID));
        assertTrue(errors.stream().anyMatch(e -> e.code.equals(ErrorCode.UNKNOWN_TYPE)
                && e.path.equals("/roots/0/value")), errors.toString());
    }

    // -- selecting a schema by title and version ----------------------------------

    private static Map<String, Object> titled(String id, String title, String version) {
        Map<String, Object> schema = rm(id, version);
        schema.put("title", title);
        return schema;
    }

    @Test void schema_can_be_selected_by_title_and_version() {
        Registry registry = makeRegistry(
                titled(ID, "openEHR RM", "1.0.0"), titled(ID + "/2.0.0", "openEHR RM", "2.0.0"));
        assertEquals(ID, registry.findSchema("openEHR RM", "1.0.0").schemaId);
        assertEquals(ID + "/2.0.0", registry.findSchema("openEHR RM", "2.0.0").schemaId);
        assertNull(registry.findSchema("openEHR RM", "3.0.0"));
    }

    @Test void title_and_version_shared_by_two_schemas_is_ambiguous() {
        Registry registry = makeRegistry(
                titled(ID, "openEHR RM", "1.0.0"), titled(OTHER_ID, "openEHR RM", "1.0.0"));
        SchemaError error = assertThrows(SchemaError.class, () -> registry.findSchema("openEHR RM", "1.0.0"));
        assertTrue(error.getMessage().contains(ID), error.getMessage());
        assertTrue(error.getMessage().contains(OTHER_ID), error.getMessage());
    }
}
