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
}
