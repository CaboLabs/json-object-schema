package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Schemas loaded in the same registry are isolated: validating against a schema only
 * sees the types of that schema and of the schemas it imports. Loading another schema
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

    /** A schema that imports rm and adds one subtype to one of its types. */
    private static Map<String, Object> extension(String name, String supertype) {
        return map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "imports", map("rm", ID),
                "types", map(name, map("extends", "rm." + supertype)));
    }

    private static List<ValidationError> validate(Registry registry, Map<String, Object> instance) {
        Schema schema = registry.getSchema(ID);
        instance.put("$schema", ID);
        instance.put("$version", "1.0.0");
        return new Validator(registry).validate(instance, schema.types.get("ELEMENT"), schema);
    }

    @Test void subtype_from_another_schema_is_not_accepted() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        registry.loadMap(extension("DV_FOREIGN", "DATA_VALUE"));

        List<ValidationError> errors = validate(registry,
                map("_type", "ELEMENT", "value", map("_type", "DV_FOREIGN")));

        assertFalse(errors.isEmpty(), "a type defined outside the validated schema was accepted");
    }

    @Test void subtype_from_another_schema_does_not_make_the_discriminator_required() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertEquals(List.of(), validate(registry, map("_type", "ELEMENT", "code", map("id", "a"))),
                "valid before the other schema is loaded");

        registry.loadMap(extension("SPECIAL_CODE", "CODE"));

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

    // -- the scope is the validated schema plus its imports, transitively ----------

    @Test void importing_schema_sees_its_own_subtypes_of_an_imported_type() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        Schema app = registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "imports", map("rm", ID),
                "types", map(
                        "DV_LOCAL", map("extends", "rm.DATA_VALUE"),
                        "Form", map("properties", map("element", map("type", "rm.ELEMENT"))))));

        // DV_LOCAL is nested inside a type defined in rm: the scope is still app's
        Map<String, Object> form = map("$schema", OTHER_ID, "$version", "1.0.0", "_type", "Form",
                "element", map("value", map("_type", "DV_LOCAL")));
        assertEquals(List.of(), new Validator(registry).validate(form, app.types.get("Form"), app));
    }

    @Test void subtype_of_an_imported_type_makes_the_discriminator_required_in_the_importing_schema() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        Schema app = registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "imports", map("rm", ID),
                "types", map(
                        "SPECIAL_CODE", map("extends", "rm.CODE"),
                        "Form", map("properties", map("element", map("type", "rm.ELEMENT"))))));

        Map<String, Object> form = map("$schema", OTHER_ID, "$version", "1.0.0", "_type", "Form",
                "element", map("code", map("id", "a")));
        List<ValidationError> errors = new Validator(registry).validate(form, app.types.get("Form"), app);
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, errors.get(0).code);
        assertEquals("/element/code", errors.get(0).path);
    }

    @Test void types_of_a_transitive_import_are_in_scope() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "imports", map("rm", ID),
                "types", map("Form", map("properties", map("element", map("type", "rm.ELEMENT"))))));
        String topId = "https://example.org/schemas/top";
        Schema top = registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", topId,
                "imports", map("forms", OTHER_ID),
                "types", map("Page", map("properties", map("form", map("type", "forms.Form"))))));

        Map<String, Object> page = map("$schema", topId, "$version", "1.0.0", "_type", "Page",
                "form", map("element", map("value", map("_type", "DV_TEXT"))));
        assertEquals(List.of(), new Validator(registry).validate(page, top.types.get("Page"), top));
    }

    @Test void a_name_collision_inside_one_scope_is_still_an_error() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertThrows(SchemaError.class, () -> registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "imports", map("rm", ID),
                "types", map("DV_TEXT", map("extends", "rm.DATA_VALUE")))));
    }

    @Test void a_schema_that_fails_to_load_is_not_left_in_the_registry() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        assertThrows(SchemaError.class, () -> registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "imports", map("rm", ID),
                "types", map("DV_TEXT", map("extends", "rm.DATA_VALUE")))));
        assertNull(registry.getSchema(OTHER_ID));
        assertDoesNotThrow(() -> registry.loadMap(extension("DV_FIXED", "DATA_VALUE")));
    }

    // -- graph documents ----------------------------------------------------------

    @Test void graph_object_with_a_type_from_another_schema_is_unknown() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        registry.loadMap(extension("DV_FOREIGN", "DATA_VALUE"));
        Map<String, Object> graph = map("$oojs", "1.0", "$schema", ID, "$version", "1.0.0",
                "roots", list(map("$id", "a", "$type", "DV_FOREIGN")));
        List<ValidationError> errors = new Validator(registry).validateGraphDocument(graph, registry.getSchema(ID));
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.UNKNOWN_TYPE, errors.get(0).code);
        assertEquals("/roots/0/$type", errors.get(0).path);
    }

    @Test void reference_to_a_graph_object_with_a_type_from_another_schema_is_unknown() {
        Registry registry = makeRegistry(rm(ID, "1.0.0"));
        registry.loadMap(extension("DV_FOREIGN", "DATA_VALUE"));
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
