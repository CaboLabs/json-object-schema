package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.PrimitiveProperty;
import org.oojs.model.PropertyDef;
import org.oojs.model.Schema;
import org.oojs.model.TypeDef;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The effective properties and required list of a type are computed once, when the load of the schema is
 * complete (issue #32), and are never stale.
 */
class EffectiveCacheTest {

    private static final String ID = "https://example.org/cache";

    private static String schemaText(String version, String extraSubtypeProperty) {
        return "{\"$oojs\":\"1.0\",\"$id\":\"" + ID + "\",\"$version\":\"" + version + "\",\"types\":{"
                + "\"Entity\":{\"abstract\":true,\"properties\":{\"id\":{\"type\":\"string\"}},\"required\":[\"id\"]},"
                + "\"Party\":{\"extends\":\"Entity\",\"properties\":{\"name\":{\"type\":\"string\"}}},"
                + "\"Person\":{\"extends\":\"Party\",\"properties\":{\"age\":{\"type\":\"integer\"}" + extraSubtypeProperty
                + ",\"name\":{\"type\":\"string\",\"minLength\":2,\"redefines\":true}},\"required\":[\"name\"]}}}";
    }

    private static PrimitiveProperty prop(String kind) {
        return new PrimitiveProperty(kind, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    // -- the TypeDef contract ----------------------------------------------------

    @Test
    void before_freeze_the_sets_follow_the_type_and_after_freeze_they_are_kept() {
        TypeDef type = new TypeDef("T", "s", false, null, null, null, null);
        type.ownProperties.put("a", prop("string"));
        type.ownRequired.add("a");
        assertEquals(List.of("a"), List.copyOf(type.effectiveProperties().keySet()));

        type.ownProperties.put("b", prop("string"));   // a type that is still being loaded
        assertEquals(List.of("a", "b"), List.copyOf(type.effectiveProperties().keySet()));

        type.freeze();
        Map<String, PropertyDef> frozen = type.effectiveProperties();
        assertSame(frozen, type.effectiveProperties());
        assertSame(type.effectiveRequired(), type.effectiveRequired());
        assertEquals(List.of("a", "b"), List.copyOf(frozen.keySet()));
        assertEquals(List.of("a"), type.effectiveRequired());
    }

    @Test
    void the_sets_are_unmodifiable_before_and_after_freeze() {
        TypeDef root = new TypeDef("R", "s", false, null, null, null, null);
        TypeDef sub = new TypeDef("S", "s", false, "R", null, null, null);
        sub.supertype = root;
        for (int i = 0; i < 2; i++) {
            for (TypeDef t : new TypeDef[] {root, sub}) {
                assertThrows(UnsupportedOperationException.class, () -> t.effectiveProperties().put("x", prop("string")));
                assertThrows(UnsupportedOperationException.class, () -> t.effectiveRequired().add("x"));
            }
            root.freeze();
            sub.freeze();
        }
    }

    // -- the sets of a loaded schema ----------------------------------------------

    @Test
    void a_loaded_type_has_the_inherited_and_the_redefined_properties_and_the_required_union() {
        Registry registry = new Registry();
        Schema schema = registry.loadJson(schemaText("1.0.0", ""));
        TypeDef person = schema.types.get("Person");

        assertEquals(List.of("id", "name", "age"), List.copyOf(person.effectiveProperties().keySet()));
        assertEquals(2, ((PrimitiveProperty) person.effectiveProperties().get("name")).minLength);
        assertEquals(List.of("id", "name"), person.effectiveRequired());
        assertSame(person.effectiveProperties(), person.effectiveProperties());

        // the supertype keeps its own definition
        TypeDef party = schema.types.get("Party");
        assertNull(((PrimitiveProperty) party.effectiveProperties().get("name")).minLength);
        assertEquals(List.of("id"), party.effectiveRequired());
    }

    @Test
    void a_schema_loaded_again_after_unload_has_its_own_sets() {
        Registry registry = new Registry();
        Schema first = registry.loadJson(schemaText("1.0.0", ""));
        assertFalse(first.types.get("Person").effectiveProperties().containsKey("email"));
        assertTrue(registry.unload(ID));

        Schema second = registry.loadJson(schemaText("1.0.0", ",\"email\":{\"type\":\"string\"}"));
        assertTrue(second.types.get("Person").effectiveProperties().containsKey("email"));
        // the schema that was unloaded keeps what it had
        assertFalse(first.types.get("Person").effectiveProperties().containsKey("email"));
    }

    @Test
    void a_schema_that_fails_to_load_is_not_registered_and_the_loaded_one_is_unchanged() {
        Registry registry = new Registry();
        Schema schema = registry.loadJson(schemaText("1.0.0", ""));
        Map<String, PropertyDef> before = schema.types.get("Person").effectiveProperties();
        // redeclares an inherited property without "redefines": a load error
        String broken = "{\"$oojs\":\"1.0\",\"$id\":\"https://example.org/other\",\"$version\":\"1.0.0\",\"types\":{"
                + "\"A\":{\"properties\":{\"x\":{\"type\":\"string\"}}},"
                + "\"B\":{\"extends\":\"A\",\"properties\":{\"x\":{\"type\":\"string\"}}}}}";
        assertThrows(SchemaError.class, () -> registry.loadJson(broken));
        assertSame(before, schema.types.get("Person").effectiveProperties());
    }

    @Test
    void validation_gives_the_same_result_from_several_threads() throws Exception {
        Registry registry = new Registry();
        Schema schema = registry.loadJson(schemaText("1.0.0", ""));
        Validator validator = new Validator(registry);
        Map<String, Object> valid = new java.util.LinkedHashMap<>();
        valid.put("$schema", ID);
        valid.put("$version", "1.0.0");
        valid.put("_type", "Person");
        valid.put("id", "1");
        valid.put("name", "Ana");
        valid.put("age", 30);
        Map<String, Object> invalid = new java.util.LinkedHashMap<>(valid);
        invalid.put("name", "A");   // shorter than the minLength of the redefined property
        invalid.remove("id");

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Boolean>> jobs = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                jobs.add(() -> {
                    for (int i = 0; i < 5_000; i++) {
                        if (!validator.validate(valid, schema.types.get("Person"), schema).isEmpty()) return false;
                        List<ValidationError> errors = validator.validate(invalid, schema.types.get("Person"), schema);
                        if (errors.size() != 2) return false;
                    }
                    return true;
                });
            }
            for (Future<Boolean> f : pool.invokeAll(jobs)) assertTrue(f.get());
        } finally {
            pool.shutdownNow();
        }
    }
}
