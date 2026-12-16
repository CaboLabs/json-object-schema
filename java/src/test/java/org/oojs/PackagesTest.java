package org.oojs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.oojs.model.Schema;
import org.oojs.model.TypeDef;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** A schema split into packages, one file per package (spec §10). */
class PackagesTest extends TestHelpers {

    private static final String ID = "https://example.org/schemas/shop";

    private static Map<String, Object> file(String pkg, List<Object> imports, Map<String, Object> types) {
        Map<String, Object> file = map(
                "$oojs", "1.0", "$id", ID, "$version", "1.0.0", "discriminator", "_type",
                "packages", map("core", "core.oojs.json", "billing", "billing.oojs.json"),
                "package", pkg);
        if (imports != null) file.put("imports", imports);
        file.put("types", types);
        return file;
    }

    private static Map<String, Object> core() {
        return file("core", null, map(
                "Entity", map("abstract", true,
                        "properties", map("id", map("type", "string")), "required", list("id")),
                "Organization", map("extends", "Entity",
                        "properties", map("name", map("type", "string")))));
    }

    private static Map<String, Object> billing() {
        return file("billing", list("core"), map(
                "Invoice", map("extends", "core.Entity", "properties", map(
                        "issuer", map("type", "core.Organization"),
                        "parties", map("type", "array", "items", map("type", "core.Entity"))))));
    }

    private static Schema load(Map<String, Object>... files) {
        return new Registry().loadMaps(List.of(files));
    }

    private static String loadError(Map<String, Object>... files) {
        return assertThrows(SchemaError.class, () -> load(files)).getMessage();
    }

    private static void assertContains(String message, String fragment) {
        assertTrue(message.contains(fragment), message);
    }

    // -- loading ----------------------------------------------------------------

    @Test void all_packages_are_one_schema() {
        Schema schema = load(core(), billing());
        assertEquals(ID, schema.schemaId);
        assertEquals("1.0.0", schema.version);
        assertEquals(java.util.Set.of("Entity", "Organization", "Invoice"), schema.types.keySet());
        assertEquals("billing", schema.types.get("Invoice").packageName);
    }

    @Test void order_of_the_files_does_not_matter() {
        assertEquals(load(core(), billing()).types.keySet(), load(billing(), core()).types.keySet());
    }

    @Test void packages_can_import_each_other() {
        Map<String, Object> core = file("core", list("billing"), map(
                "Organization", map("properties", map("last_invoice", map("type", "billing.Invoice")))));
        Map<String, Object> billing = file("billing", list("core"), map(
                "Invoice", map("properties", map("issuer", map("type", "core.Organization")))));
        Schema schema = load(core, billing);
        assertSame(schema.types.get("Organization"),
                ((org.oojs.model.TypeRefProperty) schema.types.get("Invoice").ownProperties.get("issuer")).resolvedType);
    }

    @Test void a_type_can_extend_a_type_of_an_imported_package() {
        Schema schema = load(core(), billing());
        assertSame(schema.types.get("Entity"), schema.types.get("Invoice").supertype);
    }

    @Test void a_package_can_qualify_its_own_types() {
        Map<String, Object> billing = file("billing", null, map(
                "Line", map(),
                "Invoice", map("properties", map("line", map("type", "billing.Line")))));
        assertDoesNotThrow(() -> load(core(), billing));
    }

    @Test void refType_can_point_to_an_imported_package() {
        Map<String, Object> billing = file("billing", list("core"), map(
                "Invoice", map("properties", map("issuer_id", map("refType", "core.Organization")))));
        assertDoesNotThrow(() -> load(core(), billing));
    }

    // -- schema metadata --------------------------------------------------------

    @Test void different_version_in_one_file_is_an_error() {
        Map<String, Object> billing = billing();
        billing.put("$version", "2.0.0");
        assertContains(loadError(core(), billing), "'$version' differs");
    }

    @Test void different_id_in_one_file_is_an_error() {
        Map<String, Object> billing = billing();
        billing.put("$id", ID + "/other");
        assertContains(loadError(core(), billing), "'$id' differs");
    }

    @Test void different_discriminator_in_one_file_is_an_error() {
        Map<String, Object> billing = billing();
        billing.put("discriminator", "kind");
        assertContains(loadError(core(), billing), "'discriminator' differs");
    }

    @Test void different_package_list_in_one_file_is_an_error() {
        Map<String, Object> billing = billing();
        billing.put("packages", map("core", "core.oojs.json", "billing", "billing.oojs.json", "extra", "extra.oojs.json"));
        assertContains(loadError(core(), billing), "'packages' differs");
    }

    @Test void metadata_member_present_in_only_one_file_is_an_error() {
        Map<String, Object> billing = billing();
        billing.put("additionalProperties", true);
        assertContains(loadError(core(), billing), "'additionalProperties' differs");
        Map<String, Object> core = core();
        core.put("title", "Shop");
        assertContains(loadError(core, billing()), "'title' differs");
    }

    // -- the set of files -------------------------------------------------------

    @Test void missing_package_is_an_error() {
        assertContains(loadError(core()), "package 'billing'");
    }

    @Test void one_file_of_several_cannot_be_loaded_alone_as_a_map() {
        SchemaError e = assertThrows(SchemaError.class, () -> new Registry().loadMap(core()));
        assertContains(e.getMessage(), "is missing");
    }

    @Test void package_declared_twice_is_an_error() {
        assertContains(loadError(core(), core(), billing()), "more than one file");
    }

    @Test void package_not_in_the_list_is_an_error() {
        Map<String, Object> billing = billing();
        billing.put("package", "shipping");
        assertContains(loadError(core(), billing), "not listed in 'packages'");
    }

    @Test void file_without_a_package_name_is_an_error() {
        Map<String, Object> billing = billing();
        billing.remove("package");
        assertContains(loadError(core(), billing), "missing required field 'package'");
    }

    @Test void several_files_without_packages_is_an_error() {
        Map<String, Object> a = minimalSchema();
        assertContains(loadError(a, minimalSchema()), "must declare 'packages'");
    }

    @Test void invalid_package_name_is_an_error() {
        Map<String, Object> file = map("$oojs", "1.0", "$id", ID, "$version", "1.0.0",
                "packages", map("Core", "core.oojs.json"), "package", "Core", "types", map("A", map()));
        assertContains(loadError(file), "naming rules");
    }

    @Test void package_path_outside_the_schema_directory_is_an_error() {
        for (String path : List.of("../core.json", "/etc/core.json", "a/../../core.json", "file:core.json", "")) {
            Map<String, Object> file = map("$oojs", "1.0", "$id", ID, "$version", "1.0.0",
                    "packages", map("core", path), "package", "core", "types", map("A", map()));
            assertThrows(SchemaError.class, () -> load(file), path);
        }
    }

    @Test void same_file_for_two_packages_is_an_error() {
        Map<String, Object> file = map("$oojs", "1.0", "$id", ID, "$version", "1.0.0",
                "packages", map("core", "a.json", "billing", "a.json"), "package", "core", "types", map("A", map()));
        assertContains(loadError(file), "more than one package");
    }

    // -- imports and references -------------------------------------------------

    @Test void reference_to_a_package_that_is_not_imported_is_an_error() {
        Map<String, Object> billing = file("billing", null, map(
                "Invoice", map("properties", map("issuer", map("type", "core.Organization")))));
        assertContains(loadError(core(), billing), "not in 'imports'");
    }

    @Test void imports_are_not_transitive() {
        Map<String, Object> packages = map("a", "a.json", "b", "b.json", "c", "c.json");
        Map<String, Object> a = map("$oojs", "1.0", "$id", ID, "$version", "1.0.0", "packages", packages,
                "package", "a", "types", map("A", map()));
        Map<String, Object> b = map("$oojs", "1.0", "$id", ID, "$version", "1.0.0", "packages", packages,
                "package", "b", "imports", list("a"), "types", map("B", map("extends", "a.A")));
        Map<String, Object> c = map("$oojs", "1.0", "$id", ID, "$version", "1.0.0", "packages", packages,
                "package", "c", "imports", list("b"), "types", map("C", map("extends", "a.A")));
        assertContains(loadError(a, b, c), "not in 'imports'");
    }

    @Test void unqualified_name_does_not_reach_another_package() {
        Map<String, Object> billing = file("billing", list("core"), map(
                "Invoice", map("extends", "Entity")));
        assertContains(loadError(core(), billing), "not found in package 'billing'");
    }

    @Test void unknown_type_in_an_imported_package_is_an_error() {
        Map<String, Object> billing = file("billing", list("core"), map(
                "Invoice", map("extends", "core.Ghost")));
        assertContains(loadError(core(), billing), "not found in package 'core'");
    }

    @Test void import_of_a_package_that_does_not_exist_is_an_error() {
        Map<String, Object> billing = file("billing", list("shipping"), map("Invoice", map()));
        assertContains(loadError(core(), billing), "not a package of this schema");
    }

    @Test void duplicate_import_is_an_error() {
        Map<String, Object> billing = file("billing", list("core", "core"), map("Invoice", map()));
        assertContains(loadError(core(), billing), "more than once");
    }

    @Test void import_of_another_schema_by_id_is_an_error() {
        Map<String, Object> billing = billing();
        billing.put("imports", map("core", "https://example.org/schemas/core"));
        assertContains(loadError(core(), billing), "must be an array of package names");
    }

    @Test void imports_in_a_schema_without_packages_is_an_error() {
        Map<String, Object> schema = minimalSchema();
        schema.put("imports", list("core"));
        SchemaError e = assertThrows(SchemaError.class, () -> new Registry().loadMap(schema));
        assertContains(e.getMessage(), "requires the schema to declare 'packages'");
    }

    @Test void another_loaded_schema_cannot_be_referenced() {
        Registry registry = new Registry();
        registry.loadMaps(List.of(core(), billing()));
        SchemaError e = assertThrows(SchemaError.class, () -> registry.loadMap(map(
                "$oojs", "1.0", "$id", ID + "/app", "$version", "1.0.0",
                "types", map("Special", map("extends", "core.Entity")))));
        assertContains(e.getMessage(), "not in 'imports'");
    }

    @Test void inheritance_cycle_across_packages_is_an_error() {
        Map<String, Object> core = file("core", list("billing"), map("A", map("extends", "billing.B")));
        Map<String, Object> billing = file("billing", list("core"), map("B", map("extends", "core.A")));
        assertContains(loadError(core, billing), "inheritance cycle");
    }

    @Test void redeclaring_a_property_inherited_from_another_package_is_an_error() {
        Map<String, Object> billing = file("billing", list("core"), map(
                "Invoice", map("extends", "core.Entity", "properties", map("id", map("type", "string")))));
        assertContains(loadError(core(), billing), "redeclares inherited properties");
    }

    // -- names and discriminator values -----------------------------------------

    @Test void same_type_name_in_two_packages_without_distinct_discriminator_values_is_an_error() {
        Map<String, Object> billing = file("billing", null, map("Organization", map()));
        String message = loadError(core(), billing);
        assertContains(message, "discriminator value 'Organization'");
        assertContains(message, "package 'core'");
        assertContains(message, "package 'billing'");
    }

    @Test void same_type_name_in_two_packages_with_a_discriminatorValue() {
        Map<String, Object> billing = file("billing", null, map(
                "Organization", map("discriminatorValue", "BillingOrganization")));
        Registry registry = new Registry();
        Schema schema = registry.loadMaps(List.of(core(), billing));
        TypeDef coreType = schema.types.get("core.Organization");
        TypeDef billingType = schema.types.get("billing.Organization");
        assertNotSame(coreType, billingType);
        assertSame(coreType, registry.lookupByDiscriminatorValue("Organization", schema));
        assertSame(billingType, registry.lookupByDiscriminatorValue("BillingOrganization", schema));
        assertSame(billingType, registry.resolveType("billing.Organization", schema));
    }

    @Test void resolveType_accepts_a_qualified_name() {
        Registry registry = new Registry();
        Schema schema = registry.loadMaps(List.of(core(), billing()));
        assertSame(schema.types.get("Invoice"), registry.resolveType("billing.Invoice", schema));
        assertSame(schema.types.get("Invoice"), registry.resolveType("Invoice", schema));
        assertNull(registry.resolveType("core.Invoice", schema));
    }

    // -- validation -------------------------------------------------------------

    private static List<ValidationError> validateInvoice(Map<String, Object> invoice) {
        Registry registry = new Registry();
        Schema schema = registry.loadMaps(List.of(core(), billing()));
        return new Validator(registry).validate(declared(invoice, schema), schema.types.get("Invoice"), schema);
    }

    @Test void discriminator_value_is_the_bare_type_name() {
        assertEquals(List.of(), validateInvoice(map("_type", "Invoice", "id", "1")));
    }

    @Test void package_qualified_discriminator_value_is_unknown() {
        List<ValidationError> errors = validateInvoice(map("_type", "billing.Invoice", "id", "1"));
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.UNKNOWN_TYPE, errors.get(0).code);
        assertEquals("/_type", errors.get(0).path);
    }

    @Test void properties_inherited_from_another_package_are_validated() {
        List<ValidationError> errors = validateInvoice(map("_type", "Invoice"));
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.MISSING_REQUIRED, errors.get(0).code);
    }

    @Test void polymorphism_crosses_packages() {
        assertEquals(List.of(), validateInvoice(map("_type", "Invoice", "id", "1", "parties", list(
                map("_type", "Organization", "id", "2"), map("_type", "Invoice", "id", "3")))));
    }

    @Test void subtypes_in_another_package_make_the_discriminator_required() {
        Map<String, Object> core = file("core", null, map(
                "Code", map(),
                "Entry", map("properties", map("code", map("type", "Code")))));
        Map<String, Object> billing = file("billing", list("core"), map(
                "SpecialCode", map("extends", "core.Code")));
        Registry registry = new Registry();
        Schema schema = registry.loadMaps(List.of(core, billing));
        List<ValidationError> errors = new Validator(registry).validate(
                declared(map("_type", "Entry", "code", map()), schema), schema.types.get("Entry"), schema);
        assertEquals(1, errors.size(), errors.toString());
        assertEquals(ErrorCode.MISSING_DISCRIMINATOR, errors.get(0).code);
        assertEquals("/code", errors.get(0).path);
    }

    // -- registry ---------------------------------------------------------------

    @Test void a_schema_that_fails_to_load_is_not_registered() {
        Registry registry = new Registry();
        Map<String, Object> broken = file("billing", list("core"), map("Invoice", map("extends", "core.Ghost")));
        assertThrows(SchemaError.class, () -> registry.loadMaps(List.of(core(), broken)));
        assertNull(registry.getSchema(ID));
        assertDoesNotThrow(() -> registry.loadMaps(List.of(core(), billing())));
    }

    @Test void reloading_the_same_schema_is_idempotent() {
        Registry registry = new Registry();
        Schema first = registry.loadMaps(List.of(core(), billing()));
        assertSame(first, registry.loadMaps(List.of(billing(), core())));
    }

    @Test void a_package_cannot_be_added_to_a_loaded_schema() {
        Registry registry = new Registry();
        Map<String, Object> only = map("$oojs", "1.0", "$id", ID, "$version", "1.0.0",
                "packages", map("core", "core.oojs.json"), "package", "core", "types", map("A", map()));
        registry.loadMap(only);
        SchemaError e = assertThrows(SchemaError.class, () -> registry.loadMaps(List.of(core(), billing())));
        assertContains(e.getMessage(), "cannot be added");
    }

    // -- loading from files -----------------------------------------------------

    @TempDir Path dir;

    private Path write(String name, Map<String, Object> content) throws IOException {
        Path path = dir.resolve(name);
        Files.createDirectories(path.getParent());
        Files.writeString(path, new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(content));
        return path;
    }

    @Test void loading_can_start_from_any_file() throws IOException {
        Path core = write("core.oojs.json", core());
        Path billing = write("billing.oojs.json", billing());
        for (Path start : List.of(core, billing)) {
            Schema schema = new Registry().loadFile(start.toString());
            assertEquals(java.util.Set.of("Entity", "Organization", "Invoice"), schema.types.keySet());
        }
    }

    @Test void listed_file_that_does_not_exist_is_an_error() throws IOException {
        Path core = write("core.oojs.json", core());
        SchemaError e = assertThrows(SchemaError.class, () -> new Registry().loadFile(core.toString()));
        assertContains(e.getMessage(), "'billing.oojs.json' of package 'billing' not found");
    }

    @Test void file_that_declares_another_package_than_the_listed_one_is_an_error() throws IOException {
        Path core = write("core.oojs.json", core());
        write("billing.oojs.json", core());
        SchemaError e = assertThrows(SchemaError.class, () -> new Registry().loadFile(core.toString()));
        assertContains(e.getMessage(), "listed as package 'billing' but declares package 'core'");
    }

    @Test void starting_file_must_be_the_one_listed_for_its_package() throws IOException {
        write("core.oojs.json", core());
        write("billing.oojs.json", billing());
        Path copy = write("copy.oojs.json", core());
        SchemaError e = assertThrows(SchemaError.class, () -> new Registry().loadFile(copy.toString()));
        assertContains(e.getMessage(), "which 'packages' lists as 'core.oojs.json'");
    }

    @Test void file_left_over_from_another_version_is_an_error() throws IOException {
        Path core = write("core.oojs.json", core());
        Map<String, Object> old = billing();
        old.put("$version", "0.9.0");
        write("billing.oojs.json", old);
        SchemaError e = assertThrows(SchemaError.class, () -> new Registry().loadFile(core.toString()));
        assertContains(e.getMessage(), "'$version' differs");
    }

    @Test void files_that_are_not_listed_are_ignored() throws IOException {
        Path core = write("core.oojs.json", core());
        write("billing.oojs.json", billing());
        write("stray.oojs.json", file("core", null, map("Stray", map())));
        assertNull(new Registry().loadFile(core.toString()).types.get("Stray"));
    }

    @Test void packages_in_subdirectories() throws IOException {
        Map<String, Object> packages = map("core", "core.oojs.json", "billing", "finance/billing.oojs.json");
        Map<String, Object> core = core();
        core.put("packages", packages);
        Map<String, Object> billing = billing();
        billing.put("packages", packages);
        Path first = write("core.oojs.json", core);
        Path nested = write("finance/billing.oojs.json", billing);
        assertEquals(3, new Registry().loadFile(first.toString()).types.size());
        assertEquals(3, new Registry().loadFile(nested.toString()).types.size());
    }

    // -- the examples -----------------------------------------------------------

    private static String example(String name) {
        return Paths.get(System.getProperty("user.dir")).getParent().resolve("examples").resolve(name).toString();
    }

    @Test void billing_example_loads() {
        Schema schema = new Registry().loadFile(example("billing.oojs.json"));
        assertEquals(java.util.Set.of("core", "billing"), schema.packages.keySet());
        assertSame(schema.types.get("Entity"), schema.types.get("Billable").supertype);
    }

    @Test void openehr_example_loads_from_any_of_its_files() {
        List<String> files = List.of("base-types", "common", "data-structures", "data-types", "demographic", "ehr");
        for (String name : files) {
            Schema schema = new Registry().loadFile(example("openehr-" + name + ".oojs.json"));
            assertEquals(6, schema.packages.size(), name);
        }
    }
}
