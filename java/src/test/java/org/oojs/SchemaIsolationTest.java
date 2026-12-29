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

    // -- versions of a schema loaded together (Appendix B.4) -----------------------

    private static final String V2_ID = ID + "/2.0.0";

    /** Version 2 of rm: CODE.id becomes an integer and DATA_VALUE gets a new subtype. */
    @SuppressWarnings("unchecked")
    private static Map<String, Object> rmV2() {
        Map<String, Object> schema = rm(V2_ID, "2.0.0");
        Map<String, Object> types = (Map<String, Object>) schema.get("types");
        types.put("CODE", map("properties", map("id", map("type", "integer"))));
        types.put("DV_COUNT", map("extends", "DATA_VALUE"));
        return schema;
    }

    private static List<ValidationError> validateAs(Registry registry, String id, String version,
                                                    Map<String, Object> instance) {
        Schema schema = registry.getSchema(id);
        instance.put("$schema", id);
        instance.put("$version", version);
        return new Validator(registry).validate(instance, schema.types.get("ELEMENT"), schema);
    }

    @Test void same_payload_is_valid_in_one_version_and_invalid_in_the_other() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), rmV2());

        assertEquals(List.of(), validateAs(registry, ID, "1.0.0",
                map("_type", "ELEMENT", "code", map("id", "a"))));

        List<ValidationError> errors = validateAs(registry, V2_ID, "2.0.0",
                map("_type", "ELEMENT", "code", map("id", "a")));
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.TYPE_MISMATCH, errors.get(0).code);
        assertEquals("/code/id", errors.get(0).path);
    }

    @Test void subtype_added_in_a_new_version_is_accepted_only_in_that_version() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), rmV2());

        assertEquals(List.of(), validateAs(registry, V2_ID, "2.0.0",
                map("_type", "ELEMENT", "value", map("_type", "DV_COUNT"))));

        List<ValidationError> errors = validateAs(registry, ID, "1.0.0",
                map("_type", "ELEMENT", "value", map("_type", "DV_COUNT")));
        assertEquals(1, errors.size(), errors.toString());
        assertEquals("/value/_type", errors.get(0).path);
    }

    @Test void validation_does_not_depend_on_the_order_the_versions_were_loaded() {
        Registry registry = makeRegistry(rmV2(), rm(ID, "1.0.0"));

        assertEquals(List.of(), validateAs(registry, ID, "1.0.0",
                map("_type", "ELEMENT", "code", map("id", "a"))));
        assertEquals(List.of(), validateAs(registry, V2_ID, "2.0.0",
                map("_type", "ELEMENT", "code", map("id", 1))));
    }

    @Test void data_declaring_one_version_is_not_validated_against_another() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), rmV2());
        Schema v2 = registry.getSchema(V2_ID);

        // valid for v2 in every respect except the schema and version it declares
        Map<String, Object> instance = map("$schema", ID, "$version", "1.0.0",
                "_type", "ELEMENT", "code", map("id", 1));
        List<String> codes = new Validator(registry)
                .validate(instance, v2.types.get("ELEMENT"), v2).stream().map(e -> e.code).toList();
        assertTrue(codes.contains(ErrorCode.SCHEMA_MISMATCH), codes.toString());
        assertTrue(codes.contains(ErrorCode.VERSION_MISMATCH), codes.toString());
    }

    // -- graph documents ----------------------------------------------------------

    @Test void graph_object_with_a_type_from_another_schema_is_unknown() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), extended("DV_FOREIGN", "DATA_VALUE"));
        Map<String, Object> graph = map("$oojs", "1.0", "$schema", ID, "$version", "1.0.0",
                "objects", map(
                        "a", map("_type", "DV_FOREIGN")));
        List<ValidationError> errors = new Validator(registry).validateGraphDocument(graph, registry.getSchema(ID));
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.UNKNOWN_TYPE, errors.get(0).code);
        assertEquals("/objects/a/_type", errors.get(0).path);
    }

    @Test void reference_to_a_graph_object_with_a_type_from_another_schema_is_unknown() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"), extended("DV_FOREIGN", "DATA_VALUE"));
        Map<String, Object> graph = map("$oojs", "1.0", "$schema", ID, "$version", "1.0.0",
                "objects", map(
                        "e", map("_type", "ELEMENT", "value", map("$ref-id", "v")),
                        "v", map("_type", "DV_FOREIGN")));
        List<ValidationError> errors = new Validator(registry).validateGraphDocument(graph, registry.getSchema(ID));
        assertTrue(errors.stream().anyMatch(e -> e.code.equals(ErrorCode.UNKNOWN_TYPE)
                && e.path.equals("/objects/e/value")), errors.toString());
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
