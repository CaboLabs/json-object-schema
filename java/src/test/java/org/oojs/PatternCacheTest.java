package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A {@code pattern} is compiled once per validator (issue #49), and the result of validating does not change: the
 * same matches, the same errors, and an invalid pattern reported at each validation as before.
 */
class PatternCacheTest {

    private static final String SCHEMA = "{\"$oojs\":\"1.0\",\"$id\":\"https://example.org/pattern\",\"$version\":\"1.0.0\","
            + "\"types\":{\"Customer\":{\"properties\":{\"name\":{\"type\":\"string\"}}},"
            + "\"Order\":{\"properties\":{\"code\":{\"type\":\"string\",\"pattern\":\"^[A-Z]{3}$\"},"
            + "\"bad\":{\"type\":\"string\",\"pattern\":\"([\"},"
            + "\"customer\":{\"refType\":\"Customer\",\"pattern\":\"^c-\"},"
            + "\"badRef\":{\"refType\":\"Customer\",\"pattern\":\"([\"}}}}}";

    private final Registry registry = new Registry();
    private final Schema schema = registry.loadJson(SCHEMA);
    private final Validator validator = new Validator(registry);

    private List<String> validate(String property, Object value) {
        Map<String, Object> doc = new HashMap<>();
        doc.put("_type", "Order");
        doc.put(Validator.SCHEMA_KEY, schema.schemaId);
        doc.put(Validator.VERSION_KEY, schema.version);
        doc.put(property, value);
        return validator.validate(doc, schema.types.get("Order"), schema).stream()
                .map(e -> e.path + " " + e.code + " " + e.message).collect(Collectors.toList());
    }

    @Test void a_value_is_checked_against_the_pattern_every_time() {
        for (int i = 0; i < 3; i++) {
            assertEquals(List.of(), validate("code", "ABC"));
            assertEquals(List.of("/code PATTERN_MISMATCH value does not match pattern '^[A-Z]{3}$'"), validate("code", "abc"));
        }
    }

    @Test void an_id_reference_is_checked_against_the_pattern_every_time() {
        for (int i = 0; i < 3; i++) {
            assertEquals(List.of(), validate("customer", "c-1"));
            assertEquals(List.of("/customer PATTERN_MISMATCH value does not match pattern '^c-'"), validate("customer", "x-1"));
        }
    }

    @Test void an_invalid_pattern_is_reported_at_each_validation() {
        List<String> first = validate("bad", "a");
        assertEquals(1, first.size());
        assertTrue(first.get(0).startsWith("/bad PATTERN_MISMATCH invalid pattern '(['"), first.get(0));
        assertEquals(first, validate("bad", "a"));
        assertEquals(first, validate("bad", "b"));
        List<String> ref = validate("badRef", "a");
        assertEquals(1, ref.size());
        assertTrue(ref.get(0).startsWith("/badRef PATTERN_MISMATCH invalid pattern '(['"), ref.get(0));
        assertEquals(ref, validate("badRef", "a"));
    }

    @Test void two_validators_do_not_share_results() {
        Validator other = new Validator(registry);
        Map<String, Object> doc = new HashMap<>();
        doc.put("_type", "Order");
        doc.put(Validator.SCHEMA_KEY, schema.schemaId);
        doc.put(Validator.VERSION_KEY, schema.version);
        doc.put("code", "abc");
        assertEquals(1, other.validate(doc, schema.types.get("Order"), schema).size());
        assertEquals(List.of(), validate("code", "ABC"));
    }

    @Test void concurrent_validation_gives_the_same_results() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                results.add(pool.submit((Callable<Boolean>) () -> {
                    for (int i = 0; i < 2000; i++) {
                        if (!validate("code", "ABC").isEmpty()) return false;
                        if (validate("code", "abc").size() != 1) return false;
                    }
                    return true;
                }));
            }
            for (Future<Boolean> r : results) assertTrue(r.get());
        } finally {
            pool.shutdownNow();
        }
    }
}
