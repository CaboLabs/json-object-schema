package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Error paths are RFC 6901 JSON Pointers into the instance, and the instance
 * root is the empty string (§9.1, §9.2). See issue #12.
 */
class ErrorPathTest extends TestHelpers {

    private static Map<String, Object> ownerSchema() {
        return map(
                "$oojs", "1.0",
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
        return new Validator(r).validate(instance, schema.types.get("Owner"), schema);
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
        ValidationError e = only(new Validator(r).validate(list(), schema.types.get("Owner"), schema));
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
}
