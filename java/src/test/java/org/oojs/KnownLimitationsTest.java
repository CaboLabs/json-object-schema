package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Behaviors of this implementation that differ from the specification, or that the
 * specification asks to check and are not checked. They are documented in
 * {@code java/README.md} (Known Limitations).
 *
 * <p>Each test of a limitation asserts what the implementation does today, and says in
 * its comment what the specification (or ECMA-262) expects. They pass. When one of them
 * is fixed, the test fails: change it to assert the expected behavior and move it out of
 * this class. The tests at the end are behaviors that were checked and are correct.
 */
class KnownLimitationsTest extends TestHelpers {

    private static Map<String, Object> schema(Map<String, Object> property) {
        return map("$oojs", "1.0", "$id", "https://example.org/limits", "$version", "1.0.0",
                "types", map("A", map("properties", map("p", property))));
    }

    /** The error codes of validating {"p": value} against type A of a schema with that property. */
    private static List<String> codes(Map<String, Object> property, Object value) {
        Registry registry = new Registry();
        Schema schema = registry.loadMap(schema(property));
        List<ValidationError> errors = new Validator(registry).validate(
                map("$schema", "https://example.org/limits", "$version", "1.0.0", "_type", "A", "p", value),
                schema.types.get("A"), schema);
        return errors.stream().map(e -> e.code).collect(Collectors.toList());
    }

    private static Map<String, Object> pattern(String regex) {
        return map("type", "string", "pattern", regex);
    }

    // -- Regular expressions are Java's, not ECMA-262's ---------------------------

    @Test void regex_dollar_accepts_a_final_line_break() {
        // ECMA-262: "abc\n" does not match ^abc$ ($ only matches at the end of the input).
        assertEquals(List.of(), codes(pattern("^abc$"), "abc\n"));
    }

    @Test void regex_whitespace_class_is_ascii_only() {
        // ECMA-262: \s includes Unicode spaces, so "a b" matches ^a\sb$.
        assertEquals(List.of(ErrorCode.PATTERN_MISMATCH), codes(pattern("^a\\sb$"), "a b"));
    }

    @Test void regex_empty_negated_class_is_not_accepted() {
        // ECMA-262: [^] matches any character, so ^[^]$ matches "x". Java cannot compile it,
        // and the error is reported when a value is validated, not when the schema is loaded.
        assertEquals(List.of(ErrorCode.PATTERN_MISMATCH), codes(pattern("^[^]$"), "x"));
    }

    @Test void regex_unicode_property_class_works_without_the_u_flag() {
        // ECMA-262: without the u flag \p is a literal "p", so ^\p{L}+$ does not match "abc".
        assertEquals(List.of(), codes(pattern("^\\p{L}+$"), "abc"));
    }

    // -- A pattern is not checked when the schema is loaded -----------------------

    @Test void invalid_pattern_loads_and_is_reported_when_validating() {
        // Spec §6.1.1: the value of pattern MUST be a valid regular expression, which a loader
        // can check (a load error expected).
        assertDoesNotThrow(() -> new Registry().loadMap(schema(pattern("(["))));
        assertEquals(List.of(ErrorCode.PATTERN_MISMATCH), codes(pattern("(["), "a"));
    }

    @Test void invalid_pattern_on_an_id_reference_loads_and_is_reported_when_validating() {
        Map<String, Object> property = map("refType", "A", "pattern", "([");
        assertDoesNotThrow(() -> new Registry().loadMap(schema(property)));
        assertEquals(List.of(ErrorCode.PATTERN_MISMATCH), codes(property, "a"));
    }

    // -- Unknown keywords on a property are ignored -------------------------------

    @Test void unknown_keyword_on_a_primitive_property_is_ignored() {
        // The meta-schema rejects it (additionalProperties: false).
        Map<String, Object> property = map("type", "string", "maxLegnth", 1);   // misspelled
        assertDoesNotThrow(() -> new Registry().loadMap(schema(property)));
        assertEquals(List.of(), codes(property, "a longer string"));
    }

    @Test void unknown_keyword_on_a_type_reference_and_an_id_reference_is_ignored() {
        assertDoesNotThrow(() -> new Registry().loadMap(schema(map("type", "A", "bogus", true))));
        assertDoesNotThrow(() -> new Registry().loadMap(schema(map("refType", "A", "bogus", true))));
    }

    // -- Integers beyond 2^53 lose precision in range checks ----------------------

    @Test void integer_above_2_pow_53_passes_a_maximum_it_exceeds() {
        // 9007199254740993 > 9007199254740992, so ABOVE_MAXIMUM is expected; the bounds are doubles.
        Map<String, Object> property = map("type", "integer", "maximum", 9007199254740992L);
        assertEquals(List.of(), codes(property, 9007199254740993L));
    }

    // -- Checked and correct --------------------------------------------------------

    @Test void string_length_counts_code_points() {
        assertEquals(List.of(), codes(map("type", "string", "maxLength", 1), "😀"));
    }

    @Test void multiple_of_with_decimals() {
        assertEquals(List.of(), codes(map("type", "number", "multipleOf", 0.01), 0.07));
        assertEquals(List.of(), codes(map("type", "number", "multipleOf", 0.1), 0.3));
        assertEquals(List.of(ErrorCode.NOT_MULTIPLE_OF), codes(map("type", "number", "multipleOf", 0.1), 0.35));
    }

    @Test void enum_compares_numbers_by_value() {
        assertEquals(List.of(), codes(map("type", "number", "enum", list(1)), 1.0));
    }

    @Test void pattern_is_a_search_unless_anchored() {
        assertEquals(List.of(), codes(pattern("b"), "abc"));
        assertEquals(List.of(ErrorCode.PATTERN_MISMATCH), codes(pattern("^b$"), "abc"));
    }
}
