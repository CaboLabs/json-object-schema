package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * §7.2 (issue #14): an embedded object may omit the discriminator when its
 * declared type is concrete and has no subtypes. Document roots and top-level
 * graph objects always require it, and a present discriminator is always
 * checked against the declared type.
 */
class OptionalDiscriminatorTest extends TestHelpers {

    private static final String ID = "https://example.org/schemas/optdisc";

    /**
     * Code: concrete, no subtypes. Text: concrete, extended by CodedText.
     * Base: abstract, extended by Leaf.
     */
    private static Map<String, Object> schemaMap() {
        return map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", ID,
                "types", map(
                        "Code", map(
                                "properties", map("value", map("type", "string")),
                                "required", list("value")),
                        "Text", map(
                                "properties", map("value", map("type", "string"))),
                        "CodedText", map("extends", "Text",
                                "properties", map("code", map("type", "Code"))),
                        "Base", map("abstract", true),
                        "Leaf", map("extends", "Base"),
                        "Entry", map(
                                "properties", map(
                                        "code", map("type", "Code"),
                                        "text", map("type", "Text"),
                                        "base", map("type", "Base"),
                                        "codes", map("type", "array", "items", map("type", "Code")),
                                        "texts", map("type", "array", "items", map("type", "Text"))))));
    }

    private Registry registry;
    private Schema schema;

    private List<ValidationError> validate(Map<String, Object> instance, String type) {
        if (registry == null) {
            registry = makeRegistry(schemaMap());
            schema = registry.getSchema(ID);
        }
        return new Validator(registry).validate(declared(instance, schema), schema.types.get(type), schema);
    }

    private List<ValidationError> validateEntry(Object... kv) {
        Map<String, Object> entry = map("_type", "Entry");
        for (int i = 0; i < kv.length; i += 2) entry.put((String) kv[i], kv[i + 1]);
        return validate(entry, "Entry");
    }

    private static ValidationError only(List<ValidationError> errs) {
        assertEquals(1, errs.size(), "expected exactly one error, got " + errs);
        return errs.get(0);
    }

    // -- may be omitted: concrete declared type with no subtypes ---------------

    @Test
    void concrete_without_subtypes_may_omit_discriminator() {
        assertEquals(List.of(), validateEntry("code", map("value", "a")));
    }

    @Test
    void omitted_discriminator_is_validated_as_the_declared_type() {
        ValidationError e = only(validateEntry("code", map("value", 1)));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/code/value", e.path);

        e = only(validateEntry("code", map()));
        assertEquals(ErrorCode.MISSING_REQUIRED, e.code);
        assertEquals("/code", e.path);
    }

    @Test
    void omitted_discriminator_closed_world_rejects_undeclared_properties() {
        ValidationError e = only(validateEntry("code", map("value", "a", "extra", 1)));
        assertEquals(ErrorCode.ADDITIONAL_PROPERTY, e.code);
        assertEquals("/code/extra", e.path);
    }

    @Test
    void array_items_of_concrete_type_without_subtypes_may_omit_discriminator() {
        assertEquals(List.of(), validateEntry("codes", list(map("value", "a"), map("_type", "Code", "value", "b"))));
    }

    // -- a present discriminator is still checked against the declared type ----

    @Test
    void present_discriminator_matching_declared_type_is_valid() {
        assertEquals(List.of(), validateEntry("code", map("_type", "Code", "value", "a")));
    }

    @Test
    void present_discriminator_of_another_type_is_type_mismatch() {
        ValidationError e = only(validateEntry("code", map("_type", "Text", "value", "a")));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/code/_type", e.path);
    }

    @Test
    void present_unknown_discriminator_is_unknown_type() {
        ValidationError e = only(validateEntry("code", map("_type", "Nope", "value", "a")));
        assertEquals(ErrorCode.UNKNOWN_TYPE, e.code);
        assertEquals("/code/_type", e.path);
    }

    @Test
    void present_non_string_discriminator_is_invalid() {
        ValidationError e = only(validateEntry("code", map("_type", 1, "value", "a")));
        assertEquals(ErrorCode.INVALID_DISCRIMINATOR_TYPE, e.code);
        assertEquals("/code/_type", e.path);
    }

    // -- required: declared type has subtypes, or is abstract ------------------

    @Test
    void concrete_with_subtypes_requires_discriminator() {
        ValidationError e = only(validateEntry("text", map("value", "a")));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/text", e.path);

        assertEquals(List.of(), validateEntry("text", map("_type", "Text", "value", "a")));
        assertEquals(List.of(), validateEntry("text",
                map("_type", "CodedText", "value", "a", "code", map("value", "c"))));
    }

    @Test
    void subtype_instance_without_discriminator_is_not_read_as_the_base_type() {
        ValidationError e = only(validateEntry("text", map("value", "a", "code", map("value", "c"))));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/text", e.path);
    }

    @Test
    void abstract_requires_discriminator() {
        ValidationError e = only(validateEntry("base", map()));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/base", e.path);
    }

    @Test
    void array_items_of_type_with_subtypes_require_discriminator() {
        ValidationError e = only(validateEntry("texts", list(map("_type", "Text", "value", "a"), map("value", "b"))));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/texts/1", e.path);
    }

    // -- required: document root ------------------------------------------------

    @Test
    void root_requires_discriminator_even_for_concrete_type_without_subtypes() {
        ValidationError e = only(validate(map("value", "a"), "Code"));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("", e.path);
    }

    // -- subtypes declared in another file of the schema ------------------------

    @Test
    void subtype_in_another_file_makes_discriminator_required() {
        Registry r = makeRegistry(map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "https://example.org/base",
                "types", map(
                        "Quantity", map("properties", map("magnitude", map("type", "number"))),
                        "Holder", map("properties", map("q", map("type", "Quantity"))))));
        Schema base = r.getSchema("https://example.org/base");
        Map<String, Object> holder = map("_type", "Holder", "q", map("magnitude", 1));

        assertEquals(List.of(), new Validator(r).validate(declared(holder, base), base.types.get("Holder"), base));

        r.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "https://example.org/ext",
                "imports", map("base", "https://example.org/base"),
                "types", map("Money", map("extends", "base.Quantity",
                        "properties", map("currency", map("type", "string"))))));

        ValidationError e = only(new Validator(r).validate(declared(holder, base), base.types.get("Holder"), base));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/q", e.path);
    }

    // -- graph documents ----------------------------------------------------------

    @Test
    void graph_top_level_objects_require_type_embedded_objects_follow_the_rule() {
        Registry r = makeRegistry(schemaMap());
        Schema s = r.getSchema(ID);

        Map<String, Object> ok = map("$oojs", "1.0",
                "roots", list(map("$type", "Entry", "$id", "e1", "code", map("value", "a"))),
                "objects", map("e2", map("$type", "Entry", "$id", "e2")));
        assertEquals(List.of(), new Validator(r).validateGraphDocument(declared(ok, s), s));

        Map<String, Object> missing = map("$oojs", "1.0",
                "roots", list(map("$id", "e1")),
                "objects", map("e2", map("$id", "e2"), "e3", map("$type", "Entry", "$id", "e3",
                        "text", map("value", "a"))));
        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(missing, s), s);
        assertEquals(3, errs.size(), errs.toString());
        assertTrue(errs.stream().allMatch(e -> e.code.equals(ErrorCode.MISSING_DISCRIMINATOR)), errs.toString());
        assertEquals(List.of("/roots/0", "/objects/e2", "/objects/e3/text"),
                errs.stream().map(e -> e.path).collect(java.util.stream.Collectors.toList()));
    }
}
