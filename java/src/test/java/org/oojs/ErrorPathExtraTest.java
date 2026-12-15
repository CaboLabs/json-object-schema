package org.oojs;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Error paths are RFC 6901 JSON Pointers into the instance, and the instance
 * root is the empty string (§9.1, §9.2). For graph documents the pointer is
 * relative to the graph document root (§8.12.5). See issue #12.
 */
class ErrorPathExtraTest extends TestHelpers {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static Map<String, Object> ownerSchema() {
        return map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "u",
                "types", map(
                        "Pet", map(
                                "properties", map(
                                        "name", map("type", "string"),
                                        "age", map("type", "integer")),
                                "required", list("name")),
                        "Owner", map(
                                "properties", map(
                                        "age", map("type", "integer"),
                                        "pet", map("type", "Pet"),
                                        "pets", map("type", "array", "items", map("type", "Pet"))),
                                "required", list("age"))));
    }

    private static List<ValidationError> validate(Map<String, Object> instance) {
        Registry r = makeRegistry(ownerSchema());
        Schema schema = r.getSchema("u");
        return new Validator(r).validate(declared(instance, schema), schema.types.get("Owner"), schema);
    }

    private static ValidationError only(List<ValidationError> errs) {
        assertEquals(1, errs.size(), "expected exactly one error, got " + errs);
        return errs.get(0);
    }

    @Test
    void instance_root_is_empty_string() {
        ValidationError e = only(validate(map("age", 1)));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("", e.path);
    }

    @Test
    void root_value_not_an_object_is_empty_string() {
        Registry r = makeRegistry(ownerSchema());
        Schema schema = r.getSchema("u");
        ValidationError e = only(new Validator(r).validate(declared(list(), schema), schema.types.get("Owner"), schema));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("", e.path);
    }

    @Test
    void root_property() {
        ValidationError e = only(validate(map("_type", "Owner", "age", "x")));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/age", e.path);
    }

    @Test
    void root_discriminator() {
        ValidationError e = only(validate(map("_type", "Nope", "age", 1)));
        assertEquals(ErrorCode.UNKNOWN_TYPE, e.code);
        assertEquals("/_type", e.path);
    }

    @Test
    void nested_property() {
        ValidationError e = only(validate(map("_type", "Owner", "age", 1,
                "pet", map("_type", "Pet", "name", "Rex", "age", "x"))));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/pet/age", e.path);
    }

    @Test
    void array_item_property() {
        ValidationError e = only(validate(map("_type", "Owner", "age", 1,
                "pets", list(map("_type", "Pet", "name", "Rex", "age", "x")))));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/pets/0/age", e.path);
    }

    @Test
    void reference_tokens_are_escaped() {
        ValidationError e = only(validate(map("_type", "Owner", "age", 1, "a/b~c", true)));
        assertEquals(ErrorCode.ADDITIONAL_PROPERTY, e.code);
        assertEquals("/a~1b~0c", e.path);
    }

    @Test
    void to_string_labels_the_root() {
        ValidationError e = only(validate(map("age", 1)));
        assertEquals("(root): [MISSING_DISCRIMINATOR] missing discriminator property '_type'", e.toString());
    }

    // ------------------------------------------------------------------
    // MISSING_REQUIRED: reported at the containing object, with the name in
    // params.missingProperty, as JSON Schema does (§9.2 Phase 2). See #13.
    // ------------------------------------------------------------------

    @Test
    void missing_required_at_root_is_reported_at_root() {
        ValidationError e = only(validate(map("_type", "Owner")));
        assertEquals(ErrorCode.MISSING_REQUIRED, e.code);
        assertEquals("", e.path);
        assertEquals(Map.of("missingProperty", "age"), e.params);
        assertEquals("(root): [MISSING_REQUIRED] missing required property 'age'", e.toString());
    }

    @Test
    void missing_required_nested_is_reported_at_containing_object() {
        ValidationError e = only(validate(map("_type", "Owner", "age", 1, "pet", map("_type", "Pet"))));
        assertEquals(ErrorCode.MISSING_REQUIRED, e.code);
        assertEquals("/pet", e.path);
        assertEquals(Map.of("missingProperty", "name"), e.params);
    }

    @Test
    void missing_required_in_array_item_is_reported_at_the_item() {
        ValidationError e = only(validate(map("_type", "Owner", "age", 1, "pets", list(map("_type", "Pet")))));
        assertEquals(ErrorCode.MISSING_REQUIRED, e.code);
        assertEquals("/pets/0", e.path);
        assertEquals(Map.of("missingProperty", "name"), e.params);
    }

    @Test
    void other_codes_have_empty_params() {
        ValidationError e = only(validate(map("_type", "Owner", "age", "x")));
        assertEquals(Map.of(), e.params);
    }

    // ------------------------------------------------------------------
    // Graph documents (§8.12.5)
    // ------------------------------------------------------------------

    private static Map<String, Object> graphSchema() {
        return map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "g",
                "types", map(
                        "Base", map("abstract", true,
                                "properties", map("name", map("type", "string"))),
                        "Department", map("extends", "Base",
                                "properties", map("code", map("type", "string"))),
                        "Employee", map("extends", "Base",
                                "properties", map(
                                        "age", map("type", "integer"),
                                        "department", map("type", "Department"),
                                        "tags", map("type", "array", "items", map("type", "string"))),
                                "required", list("age"))));
    }

    private static ValidationError onlyGraphError(Map<String, Object> graphDoc) {
        Registry r = makeRegistry(graphSchema());
        Schema schema = r.getSchema("g");
        ValidationError e = only(new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema));
        // The pointer must resolve against the graph document as written.
        JsonNode target = MAPPER.<JsonNode>valueToTree(graphDoc).at(e.path);
        assertFalse(target.isMissingNode(), "path " + e.path + " does not resolve in the graph document");
        return e;
    }

    private static Map<String, Object> graph(Object roots, Map<String, Object> objects) {
        return map("$oojs", "1.0", "roots", roots, "objects", objects);
    }

    private static Map<String, Object> alice(Object... extra) {
        Map<String, Object> m = map("$type", "Employee", "$id", "emp-alice", "age", 30);
        for (int i = 0; i < extra.length; i += 2) m.put((String) extra[i], extra[i + 1]);
        return m;
    }

    @Test
    void graph_root_object_property() {
        ValidationError e = onlyGraphError(graph(list(alice("age", "x")), map()));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/roots/0/age", e.path);
    }

    @Test
    void graph_root_object_array_item() {
        ValidationError e = onlyGraphError(graph(list(alice("tags", list("a", 7))), map()));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/roots/0/tags/1", e.path);
    }

    @Test
    void graph_unresolved_reference_points_at_the_property() {
        ValidationError e = onlyGraphError(graph(list(alice("department", map("$ref-id", "nope"))), map()));
        assertEquals(ErrorCode.UNRESOLVED_REFERENCE, e.code);
        assertEquals("/roots/0/department", e.path);
    }

    @Test
    void graph_non_root_object_is_addressed_by_its_id_key() {
        ValidationError e = onlyGraphError(graph(list(alice()), map(
                "dept/eng", map("$type", "Department", "$id", "dept/eng", "code", 3))));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/objects/dept~1eng/code", e.path);
    }

    @Test
    void graph_missing_type_points_at_the_object() {
        ValidationError e = onlyGraphError(graph(list(alice(), map("$id", "x")), map()));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/roots/1", e.path);
    }

    @Test
    void graph_unknown_type_points_at_dollar_type() {
        ValidationError e = onlyGraphError(graph(list(map("$type", "Nope", "$id", "x")), map()));
        assertEquals(ErrorCode.UNKNOWN_TYPE, e.code);
        assertEquals("/roots/0/$type", e.path);
    }

    @Test
    void graph_abstract_type_points_at_dollar_type_not_schema_discriminator() {
        ValidationError e = onlyGraphError(graph(list(map("$type", "Base", "$id", "b")), map()));
        assertEquals(ErrorCode.ABSTRACT_TYPE, e.code);
        assertEquals("/roots/0/$type", e.path);
    }

    @Test
    void graph_missing_required_is_reported_at_the_object() {
        ValidationError e = onlyGraphError(graph(list(map("$type", "Employee", "$id", "emp-alice")), map()));
        assertEquals(ErrorCode.MISSING_REQUIRED, e.code);
        assertEquals("/roots/0", e.path);
        assertEquals(Map.of("missingProperty", "age"), e.params);
    }
}
