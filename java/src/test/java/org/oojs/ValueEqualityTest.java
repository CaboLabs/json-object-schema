package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Equality of JSON values (spec §6.6): numbers by mathematical value, compared as {@code BigDecimal} and never as
 * a {@code double}. The language-independent cases are in {@code conformance/value-equality/}; this class tests
 * {@link JsonValues} directly, with numbers that a JSON parser cannot produce as a {@code double}, and pins what the
 * Java implementation can and cannot see of a number (see "Numbers" in the README).
 */
class ValueEqualityTest {

    private static boolean same(Number a, Number b) {
        return JsonValues.sameNumber(a, b);
    }

    private static Object c(Object v) {
        return JsonValues.canonical(v);
    }

    // -- JsonValues ----------------------------------------------------------

    @Test
    void same_value_in_different_notation() {
        assertTrue(same(1, 1.0));
        assertTrue(same(1L, new BigDecimal("1.000")));
        assertTrue(same(new BigDecimal("1E+2"), 100));
        assertTrue(same(new BigDecimal("0.10"), new BigDecimal("0.1")));
        assertTrue(same(0, -0.0));
        assertTrue(same(0, new BigDecimal("0.00")));
        assertTrue(same(new BigInteger("100"), 100L));
    }

    @Test
    void different_values_are_different_even_when_a_double_cannot_tell_them_apart() {
        // as doubles these pairs are equal; as mathematical values they are not
        assertEquals(9007199254740993.0, 9007199254740992.0);
        assertFalse(same(new BigDecimal("9007199254740993"), new BigDecimal("9007199254740992")));
        assertFalse(same(9007199254740993L, 9007199254740992L));
        assertEquals(0.1, new BigDecimal("0.1000000000000000055511151231257827").doubleValue());
        assertFalse(same(new BigDecimal("0.1000000000000000055511151231257827"), new BigDecimal("0.1")));
    }

    @Test
    void a_double_is_taken_as_the_decimal_it_prints_as() {
        // 0.1 is the number the document says, not the binary value 0.1000000000000000055...
        assertTrue(same(0.1, new BigDecimal("0.1")));
        assertTrue(same(0.1f, new BigDecimal("0.1")));
        assertFalse(same(0.1, new BigDecimal("0.1000000000000000055511151231257827")));
    }

    @Test
    void nan_and_infinity_are_not_json_numbers_and_equal_nothing() {
        assertFalse(same(Double.NaN, Double.NaN));
        assertFalse(same(Double.POSITIVE_INFINITY, 1));
    }

    @Test
    void canonical_forms_of_equal_numbers_are_equal_with_the_same_hash() {
        Object[] equal = {1, 1L, 1.0, new BigDecimal("1.00"), new BigDecimal("0.1E+1"), BigInteger.ONE};
        for (Object a : equal) {
            for (Object b : equal) {
                assertEquals(c(a), c(b));
                assertEquals(c(a).hashCode(), c(b).hashCode());
            }
        }
        assertEquals(c(0), c(-0.0));
        assertEquals(c(new BigDecimal("100")), c(new BigDecimal("1E+2")));
        assertEquals(c(new BigDecimal("100")).hashCode(), c(new BigDecimal("1E+2")).hashCode());
    }

    @Test
    void a_string_a_boolean_a_number_and_null_are_never_equal() {
        Object[] kinds = {"1", true, 1, null, List.of(), Map.of()};
        for (int i = 0; i < kinds.length; i++) {
            for (int j = 0; j < kinds.length; j++) {
                if (i != j) assertNotEquals(c(kinds[i]), c(kinds[j]), i + " and " + j);
            }
        }
        assertEquals(c(null), c(null));
        assertNotEquals(c("true"), c(true));
        assertNotEquals(c(0), c(false));
    }

    @Test
    void objects_ignore_key_order_and_arrays_do_not() {
        assertEquals(c(Map.of("a", 1, "b", 2)), c(Map.of("b", 2, "a", 1)));
        assertEquals(c(Map.of("a", 1)), c(Map.of("a", 1.0)));
        assertNotEquals(c(Map.of("a", 1)), c(Map.of("a", 1, "b", 2)));
        assertEquals(c(List.of(1, 2)), c(List.of(1.0, 2.0)));
        assertNotEquals(c(List.of(1, 2)), c(List.of(2, 1)));
        assertEquals(c(Map.of("l", List.of(Map.of("n", 1)))), c(Map.of("l", List.of(Map.of("n", 1.0)))));
    }

    // -- What the validator sees of a number ------------------------------------

    private static final String SCHEMA = "{\"$oojs\":\"1.0\",\"$id\":\"https://x/e\",\"$version\":\"1.0.0\",\"types\":{"
            + "\"T\":{\"properties\":{\"a\":{\"type\":\"array\",\"items\":{\"type\":\"number\"},\"uniqueItems\":true}}}}}";

    private static List<ValidationError> check(String array) {
        Registry registry = new Registry();
        Schema schema = registry.loadJson(SCHEMA);
        return new Validator(registry).validateJson("{\"_type\":\"T\",\"$schema\":\"https://x/e\",\"$version\":\"1.0.0\",\"a\":"
                + array + "}", "T", schema);
    }

    private static List<String> codes(List<ValidationError> errors) {
        return errors.stream().map(e -> e.code).collect(java.util.stream.Collectors.toList());
    }

    @Test
    void validateJson_compares_integers_exactly_up_to_the_range_of_long() {
        assertEquals(List.of(), codes(check("[9007199254740993, 9007199254740992]")));
        assertEquals(List.of(ErrorCode.ARRAY_DUPLICATE_ITEMS), codes(check("[9223372036854775807, 9223372036854775807]")));
    }

    @Test
    void limit_validateJson_parses_decimals_as_doubles() {
        // The parser rounds the number before the validator sees it, so these two different values arrive as the
        // same double. This is the limit that the README states; it is not a rule of the specification.
        assertEquals(List.of(ErrorCode.ARRAY_DUPLICATE_ITEMS),
                codes(check("[0.1, 0.1000000000000000055511151231257827]")));
    }

    @Test
    void limit_integers_beyond_long_are_not_numbers_for_the_validator() {
        // Jackson parses them as BigInteger, and the validator only knows Integer, Long and Double
        List<ValidationError> errors = check("[9223372036854775808]");
        assertEquals(List.of(ErrorCode.TYPE_MISMATCH), codes(errors));
    }

    @Test
    void limit_a_bigdecimal_instance_is_not_a_number_for_the_validator() {
        Registry registry = new Registry();
        Schema schema = registry.loadJson(SCHEMA);
        Map<String, Object> doc = new java.util.LinkedHashMap<>();
        doc.put("_type", "T");
        doc.put("$schema", "https://x/e");
        doc.put("$version", "1.0.0");
        doc.put("a", List.of(new BigDecimal("1.5")));
        List<ValidationError> errors = new Validator(registry).validate(doc, schema.types.get("T"), schema);
        assertEquals(List.of(ErrorCode.TYPE_MISMATCH), codes(errors));
    }
}
