package org.oojs;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.io.File;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphDocumentTest extends TestHelpers {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private Map<String, Object> employeeSchema() {
        return map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "https://example.org/schemas/employees",
                "types", map(
                        "Department", map(
                                "properties", map(
                                        "departmentId", map("type", "string"),
                                        "name", map("type", "string")),
                                "required", list("departmentId", "name")),
                        "Employee", map(
                                "properties", map(
                                        "employeeId", map("type", "string"),
                                        "name", map("type", "string"),
                                        "department", map("type", "Department"),
                                        "manager", map("type", "Employee")),
                                "required", list("employeeId", "name", "department"))));
    }

    @Test
    void two_employees_sharing_one_department() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("_type", "Employee", "employeeId", "E-001", "name", "Alice",
                                "department", map("$ref-id", "dept-eng")),
                        "emp-bob", map("_type", "Employee", "employeeId", "E-002", "name", "Bob",
                                "department", map("$ref-id", "dept-eng")),
                        "dept-eng", map("_type", "Department", "departmentId", "D-01", "name", "Engineering")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertEquals(List.of(), errs);
    }

    @Test
    void graph_with_optional_manager_reference() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("_type", "Employee", "employeeId", "E-001", "name", "Alice",
                                "department", map("$ref-id", "dept-eng")),
                        "emp-carol", map("_type", "Employee", "employeeId", "E-003", "name", "Carol",
                                "department", map("$ref-id", "dept-eng"), "manager", map("$ref-id", "emp-alice")),
                        "dept-eng", map("_type", "Department", "departmentId", "D-01", "name", "Engineering")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertEquals(List.of(), errs);
    }

    @Test
    void graph_without_references() {
        Registry r = new Registry();
        Schema schema = r.loadMap(map(
                "$oojs", "1.0", "$version", "1.0.0",
                "$id", "https://example.org/schemas/simple",
                "types", map("Tag", map(
                        "properties", map("tagId", map("type", "string"), "label", map("type", "string")),
                        "required", list("tagId", "label")))));

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "tag-1", map("_type", "Tag", "tagId", "T-1", "label", "alpha"),
                        "tag-2", map("_type", "Tag", "tagId", "T-2", "label", "beta")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertEquals(List.of(), errs);
    }

    @Test
    void mutual_manager_cycle_does_not_hang() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("_type", "Employee", "employeeId", "E-001", "name", "Alice",
                                "department", map("$ref-id", "dept-eng"), "manager", map("$ref-id", "emp-bob")),
                        "emp-bob", map("_type", "Employee", "employeeId", "E-002", "name", "Bob",
                                "department", map("$ref-id", "dept-eng"), "manager", map("$ref-id", "emp-alice")),
                        "dept-eng", map("_type", "Department", "departmentId", "D-01", "name", "Engineering")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertEquals(List.of(), errs);
    }

    @Test
    void three_node_cycle_does_not_hang() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-a", map("_type", "Employee", "employeeId", "E-A", "name", "Alpha",
                                "department", map("$ref-id", "dept-eng"), "manager", map("$ref-id", "emp-b")),
                        "emp-b", map("_type", "Employee", "employeeId", "E-B", "name", "Beta",
                                "department", map("$ref-id", "dept-eng"), "manager", map("$ref-id", "emp-c")),
                        "emp-c", map("_type", "Employee", "employeeId", "E-C", "name", "Gamma",
                                "department", map("$ref-id", "dept-eng"), "manager", map("$ref-id", "emp-a")),
                        "dept-eng", map("_type", "Department", "departmentId", "D-01", "name", "Engineering")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertEquals(List.of(), errs);
    }

    @Test
    void missing_required_field_in_referencing_object() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("_type", "Employee", "name", "Alice",
                                "department", map("$ref-id", "dept-eng")),
                        "dept-eng", map("_type", "Department", "departmentId", "D-01", "name", "Engineering")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertFalse(errs.isEmpty());
        assertTrue(hasCode(errs, ErrorCode.MISSING_REQUIRED));
    }

    @Test
    void missing_required_field_in_referenced_object() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("_type", "Employee", "employeeId", "E-001", "name", "Alice",
                                "department", map("$ref-id", "dept-eng")),
                        "dept-eng", map("_type", "Department")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertFalse(errs.isEmpty());
        assertTrue(hasCode(errs, ErrorCode.MISSING_REQUIRED));
    }

    @Test
    void unresolved_ref_id_produces_error() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("_type", "Employee", "employeeId", "E-001", "name", "Alice",
                                "department", map("$ref-id", "does-not-exist"))));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertFalse(errs.isEmpty());
        assertTrue(hasCode(errs, ErrorCode.UNRESOLVED_REFERENCE));
    }

    @Test
    void ref_id_type_mismatch_produces_error() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("_type", "Employee", "employeeId", "E-001", "name", "Alice",
                                "department", map("$ref-id", "not-a-dept")),
                        "not-a-dept", map("_type", "Employee", "employeeId", "E-999", "name", "Impostor",
                                "department", map("$ref-id", "not-a-dept"))));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertFalse(errs.isEmpty());
        assertTrue(hasCode(errs, ErrorCode.TYPE_MISMATCH));
    }

    @Test
    void object_missing_type_produces_error() {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());

        Map<String, Object> graphDoc = map(
                "$oojs", "1.0",
                "objects", map(
                        "emp-alice", map("employeeId", "E-001", "name", "Alice")));

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
        assertFalse(errs.isEmpty());
        assertTrue(hasCode(errs, ErrorCode.MISSING_DISCRIMINATOR));
    }

    private List<ValidationError> validateEmployees(Map<String, Object> graphDoc) {
        Registry r = new Registry();
        Schema schema = r.loadMap(employeeSchema());
        return new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema);
    }

    private static ValidationError only(List<ValidationError> errors) {
        assertEquals(1, errors.size(), errors.toString());
        return errors.get(0);
    }

    @Test
    void objects_is_required() {
        ValidationError e = only(validateEmployees(map("$oojs", "1.0", "roots", list())));
        assertEquals(ErrorCode.MISSING_REQUIRED, e.code);
        assertEquals("", e.path);
        assertEquals(Map.of("missingProperty", "objects"), e.params);
    }

    @Test
    void objects_must_be_a_map_of_objects() {
        ValidationError notAMap = only(validateEmployees(map("$oojs", "1.0", "objects", list())));
        assertEquals(ErrorCode.TYPE_MISMATCH, notAMap.code);
        assertEquals("/objects", notAMap.path);

        ValidationError notAnObject = only(validateEmployees(map("$oojs", "1.0", "objects", map("a", "x"))));
        assertEquals(ErrorCode.TYPE_MISMATCH, notAnObject.code);
        assertEquals("/objects/a", notAnObject.path);
    }

    @Test
    void graph_objects_use_the_discriminator_of_the_schema() {
        Map<String, Object> schemaMap = employeeSchema();
        schemaMap.put("discriminator", "kind");
        Registry r = new Registry();
        Schema schema = r.loadMap(schemaMap);
        Map<String, Object> graphDoc = map("$oojs", "1.0", "objects", map(
                "d", map("kind", "Department", "departmentId", "D-01", "name", "Engineering"),
                "e", map("kind", "Employee", "employeeId", "E-001", "name", "Alice",
                        "department", map("$ref-id", "d"))));
        assertEquals(List.of(), new Validator(r).validateGraphDocument(declared(graphDoc, schema), schema));
    }

    @Test
    void discriminator_must_be_a_string() {
        ValidationError e = only(validateEmployees(map("$oojs", "1.0", "objects", map("a", map("_type", 1)))));
        assertEquals(ErrorCode.INVALID_DISCRIMINATOR_TYPE, e.code);
        assertEquals("/objects/a/_type", e.path);
    }

    @Test
    void an_object_does_not_repeat_its_id() {
        ValidationError e = only(validateEmployees(map("$oojs", "1.0", "objects", map(
                "dept-eng", map("_type", "Department", "$id", "dept-eng",
                        "departmentId", "D-01", "name", "Engineering")))));
        assertEquals(ErrorCode.ADDITIONAL_PROPERTY, e.code);
        assertEquals("/objects/dept-eng/$id", e.path);
    }

    @Test
    @SuppressWarnings("unchecked")
    void graph_document_example_file() throws Exception {
        String examples = Paths.get(System.getProperty("user.dir")).getParent().resolve("examples").toString();
        Registry r = new Registry();
        Schema schema = r.loadFile(examples + "/graph-document.oojs.json");
        Map<String, Object> graphDoc = MAPPER.readValue(new File(examples + "/graph-document.json"), Map.class);

        Map<String, Object> cleanDoc = new LinkedHashMap<>(graphDoc);
        cleanDoc.remove("_comment");

        List<ValidationError> errs = new Validator(r).validateGraphDocument(declared(cleanDoc, schema), schema);
        assertEquals(List.of(), errs);
    }
}
