package org.oojs;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;
import org.oojs.model.TypeDef;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An instance must not validate when its discriminator names a type that the schema
 * does not define, or a type that is not a subtype of the declared type (§7.5).
 *
 * <p>The cases come from CaboLabs/openEHR-SDK#241, and use minimal versions of the
 * openEHR RM classes: ELEMENT.value is declared as the abstract DATA_VALUE, and
 * HISTORY.events as a list of the abstract EVENT.
 */
class TypeValidationTest extends TestHelpers {

    private static final String ID = "https://example.org/schemas/rm";
    private static final String OTHER_ID = "https://example.org/schemas/other";

    private Registry registry;
    private Schema schema;

    private static Map<String, Object> rmSchema() {
        return map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", ID,
                "types", map(
                        "ELEMENT", map(
                                "properties", map("value", map("type", "DATA_VALUE"))),
                        "DATA_VALUE", map("abstract", true),
                        "DV_TEXT", map("extends", "DATA_VALUE",
                                "properties", map("value", map("type", "string"))),
                        "DV_BOOLEAN", map("extends", "DATA_VALUE",
                                "properties", map("value", map("type", "boolean"))),
                        "HISTORY", map(
                                "properties", map(
                                        "events", map("type", "array", "items", map("type", "EVENT")))),
                        "EVENT", map("abstract", true),
                        "POINT_EVENT", map("extends", "EVENT"),
                        "INTERVAL_EVENT", map("extends", "EVENT"),
                        // defined in the schema, but neither a DATA_VALUE nor an EVENT
                        "CODE_PHRASE", map(
                                "properties", map("code_string", map("type", "string")))));
    }

    @BeforeEach void setUp() {
        registry = makeRegistry(rmSchema());
        schema = registry.getSchema(ID);
    }

    private List<ValidationError> validate(String rootType, Map<String, Object> instance) {
        instance.put("$schema", ID);
        instance.put("$version", "1.0.0");
        return new Validator(registry).validate(instance, schema.types.get(rootType), schema);
    }

    private void assertSingleError(String code, String path, List<ValidationError> errors) {
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(code, errors.get(0).code, errors.toString());
        assertEquals(path, errors.get(0).path, errors.toString());
    }

    // -- Document root ---------------------------------------------------

    @Test void root_with_a_type_the_schema_does_not_define() {
        assertSingleError(ErrorCode.UNKNOWN_TYPE, "/_type",
                validate("ELEMENT", map("_type", "WHATEVER")));
    }

    @Test void root_with_a_defined_type_that_is_not_the_target() {
        assertSingleError(ErrorCode.TYPE_MISMATCH, "/_type",
                validate("ELEMENT", map("_type", "CODE_PHRASE")));
    }

    @Test void root_target_name_not_defined_in_the_schema() {
        assertThrows(IllegalArgumentException.class, () -> new Validator(registry)
                .validateJson("{\"_type\":\"WHATEVER\"}", "WHATEVER", schema));
    }

    /**
     * The type exists in the registry, but in another schema that the validated schema
     * does not import. The document declares the first schema, so it must not validate.
     */
    @Test void root_with_a_type_defined_only_in_another_loaded_schema() {
        Schema other = registry.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0", "$id", OTHER_ID,
                "types", map("WHATEVER", map(
                        "properties", map("q", map("type", "integer"))))));
        TypeDef foreign = other.types.get("WHATEVER");

        Map<String, Object> instance = map(
                "$schema", ID, "$version", "1.0.0", "_type", "WHATEVER", "q", 1);
        List<ValidationError> errors = new Validator(registry).validate(instance, foreign, schema);

        assertFalse(errors.isEmpty(),
                "a document declaring " + ID + " validated as a type that schema does not define");
    }

    // -- ELEMENT.value: DATA_VALUE (abstract) -----------------------------

    @Test void element_value_accepts_each_subtype_of_data_value() {
        assertEquals(List.of(), validate("ELEMENT", map("_type", "ELEMENT",
                "value", map("_type", "DV_TEXT", "value", "a"))));
        assertEquals(List.of(), validate("ELEMENT", map("_type", "ELEMENT",
                "value", map("_type", "DV_BOOLEAN", "value", true))));
    }

    @Test void element_value_with_a_type_the_schema_does_not_define() {
        assertSingleError(ErrorCode.UNKNOWN_TYPE, "/value/_type",
                validate("ELEMENT", map("_type", "ELEMENT", "value", map("_type", "FOO", "x", 1))));
    }

    @Test void element_value_with_a_type_that_is_not_a_data_value() {
        assertSingleError(ErrorCode.TYPE_MISMATCH, "/value/_type",
                validate("ELEMENT", map("_type", "ELEMENT", "value", map("_type", "CODE_PHRASE"))));
    }

    @Test void element_value_with_the_abstract_type_itself() {
        assertSingleError(ErrorCode.ABSTRACT_TYPE, "/value/_type",
                validate("ELEMENT", map("_type", "ELEMENT", "value", map("_type", "DATA_VALUE"))));
    }

    // -- HISTORY.events: List<EVENT>, EVENT abstract ----------------------

    @Test void history_events_accepts_each_subtype_of_event() {
        assertEquals(List.of(), validate("HISTORY", map("_type", "HISTORY",
                "events", list(map("_type", "POINT_EVENT"), map("_type", "INTERVAL_EVENT")))));
    }

    @Test void history_event_with_a_type_the_schema_does_not_define() {
        assertSingleError(ErrorCode.UNKNOWN_TYPE, "/events/0/_type",
                validate("HISTORY", map("_type", "HISTORY", "events", list(map("_type", "FOO", "x", 1)))));
    }

    @Test void history_event_with_a_type_that_is_not_an_event() {
        assertSingleError(ErrorCode.TYPE_MISMATCH, "/events/0/_type",
                validate("HISTORY", map("_type", "HISTORY", "events", list(map("_type", "CODE_PHRASE")))));
    }

    @Test void history_event_with_the_abstract_type_itself() {
        assertSingleError(ErrorCode.ABSTRACT_TYPE, "/events/0/_type",
                validate("HISTORY", map("_type", "HISTORY", "events", list(map("_type", "EVENT")))));
    }

    @Test void only_the_invalid_event_in_a_list_is_reported() {
        assertSingleError(ErrorCode.TYPE_MISMATCH, "/events/1/_type",
                validate("HISTORY", map("_type", "HISTORY",
                        "events", list(map("_type", "POINT_EVENT"), map("_type", "DV_TEXT", "value", "a")))));
    }
}
