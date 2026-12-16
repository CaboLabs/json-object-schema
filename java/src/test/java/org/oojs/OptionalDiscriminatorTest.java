package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;
import org.oojs.model.TypeDef;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
     * Base: abstract, extended by Leaf. Wrapper: concrete, no subtypes, holds a
     * Code and a Text.
     */
    private static Map<String, Object> schemaMap() {
        return map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", ID,
                "types", map(
                        "Wrapper", map(
                                "properties", map(
                                        "code", map("type", "Code"),
                                        "text", map("type", "Text"))),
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
                                        "wrapper", map("type", "Wrapper"),
                                        "codes", map("type", "array", "items", map("type", "Code")),
                                        "texts", map("type", "array", "items", map("type", "Text")),
                                        "bases", map("type", "array", "items", map("type", "Base"))))));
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
    void present_abstract_discriminator_is_abstract_type() {
        ValidationError e = only(validateEntry("code", map("_type", "Base", "value", "a")));
        assertEquals(ErrorCode.ABSTRACT_TYPE, e.code);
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

    @Test
    void array_items_of_abstract_type_require_discriminator() {
        ValidationError e = only(validateEntry("bases", list(map("_type", "Leaf"), map())));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/bases/1", e.path);
    }

    // -- the rule applies at every nesting level ---------------------------------

    @Test
    void nested_objects_may_all_omit_discriminator() {
        assertEquals(List.of(), validateEntry("wrapper", map("code", map("value", "a"))));
    }

    @Test
    void nested_object_without_discriminator_is_validated_as_declared_type() {
        ValidationError e = only(validateEntry("wrapper", map("code", map("value", 1))));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/wrapper/code/value", e.path);
    }

    @Test
    void nested_object_of_type_with_subtypes_still_requires_discriminator() {
        // Wrapper may omit it, but the Text it holds has a subtype (CodedText)
        ValidationError e = only(validateEntry("wrapper", map("text", map("value", "a"))));
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, e.code);
        assertEquals("/wrapper/text", e.path);

        assertEquals(List.of(), validateEntry("wrapper", map("text", map("_type", "Text", "value", "a"))));
    }

    // -- open-world mode ---------------------------------------------------------

    @Test
    void omitted_discriminator_open_world_ignores_undeclared_properties() {
        Map<String, Object> open = schemaMap();
        open.put("$id", ID + "/open");
        open.put("additionalProperties", true);
        Registry r = makeRegistry(open);
        Schema s = r.getSchema(ID + "/open");
        Map<String, Object> entry = map("_type", "Entry", "code", map("value", "a", "extra", 1));
        assertEquals(List.of(), new Validator(r).validate(declared(entry, s), s.types.get("Entry"), s));

        // still validated as the declared type
        entry = map("_type", "Entry", "code", map("value", 1, "extra", 1));
        ValidationError e = only(new Validator(r).validate(declared(entry, s), s.types.get("Entry"), s));
        assertEquals(ErrorCode.TYPE_MISMATCH, e.code);
        assertEquals("/code/value", e.path);
    }

    // -- declared type from an imported schema ------------------------------------

    @Test
    void imported_concrete_type_without_subtypes_may_omit_discriminator() {
        Registry r = makeRegistry(
                map("$oojs", "1.0", "$version", "1.0.0", "$id", "https://example.org/lib",
                        "discriminator", "kind",
                        "types", map("Unit", map(
                                "properties", map("symbol", map("type", "string")),
                                "required", list("symbol")))),
                map("$oojs", "1.0", "$version", "1.0.0", "$id", "https://example.org/app",
                        "imports", map("lib", "https://example.org/lib"),
                        "types", map("Measure", map(
                                "properties", map("unit", map("type", "lib.Unit"))))));
        Schema app = r.getSchema("https://example.org/app");
        TypeDef measure = app.types.get("Measure");

        assertEquals(List.of(), new Validator(r).validate(
                declared(map("_type", "Measure", "unit", map("symbol", "kg")), app), measure, app));

        ValidationError e = only(new Validator(r).validate(
                declared(map("_type", "Measure", "unit", map()), app), measure, app));
        assertEquals(ErrorCode.MISSING_REQUIRED, e.code);
        assertEquals("/unit", e.path);

        // when present, the imported schema's discriminator name ("kind") carries it
        String unitDv = r.getSchema("https://example.org/lib").types.get("Unit").getEffectiveDiscriminatorValue();
        assertEquals(List.of(), new Validator(r).validate(
                declared(map("_type", "Measure", "unit", map("kind", unitDv, "symbol", "kg")), app), measure, app));
        e = only(new Validator(r).validate(
                declared(map("_type", "Measure", "unit", map("kind", "Nope", "symbol", "kg")), app), measure, app));
        assertEquals(ErrorCode.UNKNOWN_TYPE, e.code);
        assertEquals("/unit/kind", e.path);
    }

    // -- Registry.hasSubtypes -----------------------------------------------------

    @Test
    void registry_has_subtypes() {
        Registry r = makeRegistry(schemaMap());
        Schema s = r.getSchema(ID);
        assertTrue(r.hasSubtypes(s.types.get("Text"), s));
        assertTrue(r.hasSubtypes(s.types.get("Base"), s));
        assertFalse(r.hasSubtypes(s.types.get("Code"), s));
        assertFalse(r.hasSubtypes(s.types.get("CodedText"), s));
        assertFalse(r.hasSubtypes(s.types.get("Leaf"), s));
        assertFalse(r.hasSubtypes(s.types.get("Entry"), s));

        // a schema that imports this one and extends Code sees the subtype;
        // this schema does not, since it does not import the other one
        Schema ext = r.loadMap(map("$oojs", "1.0", "$version", "1.0.0", "$id", ID + "/ext",
                "imports", map("o", ID),
                "types", map("SpecialCode", map("extends", "o.Code"))));
        assertTrue(r.hasSubtypes(s.types.get("Code"), ext));
        assertFalse(r.hasSubtypes(s.types.get("Code"), s));
        assertFalse(r.hasSubtypes(s.types.get("Entry"), ext));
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
    void subtype_in_another_file_counts_only_where_that_file_is_in_scope() {
        Registry r = makeRegistry(map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "https://example.org/base",
                "types", map(
                        "Quantity", map("properties", map("magnitude", map("type", "number"))),
                        "Holder", map("properties", map("q", map("type", "Quantity"))))));
        Schema base = r.getSchema("https://example.org/base");
        Map<String, Object> holder = map("_type", "Holder", "q", map("magnitude", 1));

        assertEquals(List.of(), new Validator(r).validate(declared(holder, base), base.types.get("Holder"), base));

        Schema ext = r.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "https://example.org/ext",
                "imports", map("base", "https://example.org/base"),
                "types", map("Money", map("extends", "base.Quantity",
                        "properties", map("currency", map("type", "string"))))));

        // base does not import ext, so Money does not exist for base (§10.5)
        assertEquals(List.of(), new Validator(r).validate(declared(holder, base), base.types.get("Holder"), base));

        // ext imports base, so for ext the same Quantity has a subtype
        ValidationError e = only(new Validator(r).validate(declared(holder, ext), base.types.get("Holder"), ext));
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
