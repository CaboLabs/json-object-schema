package org.oojs;

import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/** Unloading a schema from the registry (Appendix B.5). */
class UnloadTest extends TestHelpers {

    private static final String ID = "https://example.org/schemas/rm";
    private static final String ID2 = ID + "/2.0.0";
    private static final String SHOP = "https://example.org/schemas/shop";

    private static Map<String, Object> rm(String id, String version, String title) {
        return map(
                "$oojs", "1.0", "$version", version, "$id", id, "title", title,
                "types", map(
                        "ELEMENT", map("properties", map("value", map("type", "DATA_VALUE")), "required", list("value")),
                        "DATA_VALUE", map("abstract", true),
                        "DV_TEXT", map("extends", "DATA_VALUE", "properties", map("text", map("type", "string")))));
    }

    private static Map<String, Object> doc(String id, String version) {
        return map("$schema", id, "$version", version, "_type", "ELEMENT",
                "value", map("_type", "DV_TEXT", "text", "a"));
    }

    private static List<ValidationError> validate(Registry registry, Schema schema, Map<String, Object> doc) {
        return new Validator(registry).validate(doc, schema.types.get("ELEMENT"), schema);
    }

    private static Map<String, Object> shopFile(String pkg, List<Object> imports, Map<String, Object> types) {
        Map<String, Object> file = map(
                "$oojs", "1.0", "$id", SHOP, "$version", "1.0.0", "discriminator", "_type",
                "packages", map("core", "core.oojs.json", "billing", "billing.oojs.json"),
                "package", pkg);
        if (imports != null) file.put("imports", imports);
        file.put("types", types);
        return file;
    }

    private static List<Map<String, Object>> shop() {
        return List.of(
                shopFile("core", null, map("Organization", map("properties", map("name", map("type", "string"))))),
                shopFile("billing", list("core"), map("Invoice", map("properties",
                        map("issuer", map("type", "core.Organization"))))));
    }

    @Test void unloaded_schema_is_no_longer_found() {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"));
        assertNotNull(registry.findSchema("RM", "1.0.0"));

        assertTrue(registry.unload(ID));

        assertNull(registry.getSchema(ID));
        assertNull(registry.findSchema("RM", "1.0.0"));
        assertNull(registry.resolveTypeIn("ELEMENT", ID));
    }

    @Test void document_of_the_unloaded_version_is_not_validated_against_another_version() {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"), rm(ID2, "2.0.0", "RM"));
        registry.unload(ID);

        // The only schema left is version 2: a document that declares version 1 is rejected, not validated.
        Schema v2 = registry.getSchema(ID2);
        List<ValidationError> errors = validate(registry, v2, doc(ID, "1.0.0"));
        List<String> codes = errors.stream().map(e -> e.code).toList();
        assertTrue(codes.contains(ErrorCode.SCHEMA_MISMATCH), codes.toString());
        assertTrue(codes.stream().allMatch(c -> c.equals(ErrorCode.SCHEMA_MISMATCH) || c.equals(ErrorCode.VERSION_MISMATCH)),
                "only the declaration is reported, the content is not validated: " + codes);
        assertNull(registry.getSchema(ID), "a loader that resolves $schema finds nothing");
    }

    @Test void validation_against_the_other_version_is_unchanged() {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"), rm(ID2, "2.0.0", "RM"));
        Schema v2 = registry.getSchema(ID2);
        assertTrue(validate(registry, v2, doc(ID2, "2.0.0")).isEmpty());

        registry.unload(ID);

        assertSame(v2, registry.getSchema(ID2));
        assertTrue(validate(registry, v2, doc(ID2, "2.0.0")).isEmpty());
        Map<String, Object> bad = doc(ID2, "2.0.0");
        bad.put("value", map("_type", "DV_TEXT", "text", 1));
        assertEquals(List.of(ErrorCode.TYPE_MISMATCH), validate(registry, v2, bad).stream().map(e -> e.code).toList());
    }

    @Test void multi_file_schema_is_removed_as_a_whole() {
        Registry registry = new Registry();
        registry.loadMaps(shop());
        assertNotNull(registry.resolveTypeIn("billing.Invoice", SHOP));
        assertNotNull(registry.resolveTypeIn("core.Organization", SHOP));

        assertTrue(registry.unload(SHOP));

        assertNull(registry.getSchema(SHOP));
        assertNull(registry.resolveTypeIn("billing.Invoice", SHOP));
        assertNull(registry.resolveTypeIn("core.Organization", SHOP));
    }

    @Test void same_id_can_be_loaded_again_even_with_another_version_or_packages() {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"));
        registry.unload(ID);

        // A loaded $id cannot change version (§4.3); an unloaded one is free.
        Schema again = registry.loadMap(rm(ID, "1.1.0", "RM"));
        assertEquals("1.1.0", again.version);
        assertSame(again, registry.getSchema(ID));
        assertTrue(validate(registry, again, doc(ID, "1.1.0")).isEmpty());

        registry.unload(ID);
        Registry other = new Registry();
        other.loadMaps(shop());
        other.unload(SHOP);
        other.loadMap(map("$oojs", "1.0", "$id", SHOP, "$version", "1.0.0", "types", map("A", map())));
        assertNotNull(other.resolveTypeIn("A", SHOP));
    }

    @Test void unloading_an_unknown_id_returns_false_and_changes_nothing() {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"));
        Schema loaded = registry.getSchema(ID);

        assertFalse(registry.unload("https://example.org/schemas/none"));
        assertFalse(registry.unload(null));

        assertSame(loaded, registry.getSchema(ID));
        assertTrue(validate(registry, loaded, doc(ID, "1.0.0")).isEmpty());
        assertFalse(registry.unload("https://example.org/schemas/none"));
        assertTrue(registry.unload(ID));
        assertFalse(registry.unload(ID), "already unloaded");
    }

    @Test void unloading_one_of_two_schemas_with_the_same_title_and_version_removes_the_ambiguity() {
        String other = "https://example.org/schemas/other";
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"), rm(other, "1.0.0", "RM"));
        assertThrows(SchemaError.class, () -> registry.findSchema("RM", "1.0.0"));

        registry.unload(other);

        assertEquals(ID, registry.findSchema("RM", "1.0.0").schemaId);
    }

    @Test void schema_held_by_the_caller_still_validates_and_is_not_added_back() {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"));
        Schema held = registry.getSchema(ID);
        registry.unload(ID);

        assertTrue(validate(registry, held, doc(ID, "1.0.0")).isEmpty(), "a validation completes against its schema");
        assertNull(registry.getSchema(ID), "validating must not put the schema back");
    }

    @Test void schema_held_by_the_caller_is_not_mixed_with_a_reload_of_the_same_id() {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"));
        Schema held = registry.getSchema(ID);
        registry.unload(ID);
        Map<String, Object> changed = rm(ID, "1.0.0", "RM");
        @SuppressWarnings("unchecked")
        Map<String, Object> types = (Map<String, Object>) changed.get("types");
        types.put("DV_OTHER", map("extends", "DATA_VALUE"));
        Schema reloaded = registry.loadMap(changed);

        assertNotSame(held, reloaded);
        assertTrue(validate(registry, held, doc(ID, "1.0.0")).isEmpty());
        assertTrue(validate(registry, reloaded, doc(ID, "1.0.0")).isEmpty());
    }

    @Test void validations_running_while_a_schema_is_unloaded_and_reloaded_complete() throws Exception {
        Registry registry = makeRegistry(rm(ID, "1.0.0", "RM"));
        ExecutorService pool = Executors.newFixedThreadPool(4);
        AtomicBoolean stop = new AtomicBoolean();
        List<Future<Integer>> readers = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            readers.add(pool.submit(() -> {
                int validations = 0;
                while (!stop.get()) {
                    Schema schema = registry.getSchema(ID);
                    if (schema == null) continue;       // not loaded at this moment
                    List<ValidationError> errors = validate(registry, schema, doc(ID, "1.0.0"));
                    if (!errors.isEmpty()) throw new AssertionError("validation failed: " + errors);
                    validations++;
                }
                return validations;
            }));
        }
        Future<?> writer = pool.submit(() -> {
            for (int i = 0; i < 300; i++) {
                registry.unload(ID);
                registry.loadMap(rm(ID, "1.0.0", "RM"));
            }
        });
        writer.get(60, TimeUnit.SECONDS);
        stop.set(true);
        for (Future<Integer> reader : readers) assertTrue(reader.get(60, TimeUnit.SECONDS) >= 0);
        pool.shutdown();
        assertNotNull(registry.getSchema(ID));
    }
}
