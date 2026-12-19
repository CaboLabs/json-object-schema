package org.oojs;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;
import org.oojs.model.TypeDef;
import org.oojs.model.TypeRefProperty;

import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The OOJS schema of the openEHR RM 1.0.2 ({@code examples/openehr-rm-1.0.2}): the property redefinitions of the
 * specification (issue #34) and the places where the schema does not follow the text of the 1.0.2 specification
 * (see the README of the schema).
 */
class OpenEhrRm102Test {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static Schema schema;
    private static Validator validator;

    @BeforeAll
    static void load() {
        Registry registry = new Registry();
        schema = registry.loadFile(Paths.get(System.getProperty("user.dir")).getParent()
                .resolve("examples").resolve("openehr-rm-1.0.2").resolve("support.oojs.json").toString());
        validator = new Validator(registry);
    }

    /** Validates a document written with ' for ", as the type named by its _type. */
    @SuppressWarnings("unchecked")
    private static List<String> check(String json) throws Exception {
        Map<String, Object> doc = MAPPER.readValue(json.replace('\'', '"'), Map.class);
        doc.put(Validator.SCHEMA_KEY, schema.schemaId);
        doc.put(Validator.VERSION_KEY, schema.version);
        TypeDef type = schema.types.get((String) doc.get("_type"));
        assertNotNull(type, "type " + doc.get("_type"));
        return validator.validate(doc, type, schema).stream()
                .map(e -> e.path + " " + e.code).collect(Collectors.toList());
    }

    private static void valid(String json) throws Exception {
        assertEquals(List.of(), check(json));
    }

    private static void invalid(String json, String... expected) throws Exception {
        assertEquals(List.of(expected), check(json));
    }

    private static final String HIER = "{'_type':'HIER_OBJECT_ID','value':'cd2a4a5b-9a51-4e5e-9b4f-6c2d6c0a0e11'}";
    private static final String VERSION = "{'_type':'OBJECT_VERSION_ID','value':'cd2a4a5b-9a51-4e5e-9b4f-6c2d6c0a0e11::sys::1'}";
    private static final String NAME = "'name':{'value':'x'},'archetype_node_id':'at0001'";
    private static final String ELEMENT = "{'_type':'ELEMENT'," + NAME + "}";
    private static final String CODE = "{'terminology_id':{'value':'openehr'},'code_string':'1'}";

    private static TypeRefProperty reference(String type, String property) {
        return (TypeRefProperty) schema.types.get(type).effectiveProperties().get(property);
    }

    // -- the schema ----------------------------------------------------------------

    @Test void loads_as_one_schema_of_eight_packages() {
        assertEquals(Set.of("support", "data_types", "data_structures", "common", "ehr", "demographic",
                "ehr_extract", "integration"), schema.packages.keySet());
        assertEquals("https://cabolabs.com/openehr/oojs/rm/1.0.2", schema.schemaId);
    }

    // -- redefinitions of the specification (spec §6.5) ----------------------------

    @Test void the_redefinitions_of_the_specification_are_loaded_as_such() {
        // LOCATABLE_REF.id: OBJECT_ID -> UID_BASED_ID; EXTRACT_*.uid: UID_BASED_ID -> HIER_OBJECT_ID;
        // the content items' item: Any -> LOCATABLE / X_VERSIONED_OBJECT
        assertSame(schema.types.get("UID_BASED_ID"), reference("LOCATABLE_REF", "id").resolvedType);
        for (String type : List.of("EXTRACT_REQUEST", "EXTRACT_ACTION_REQUEST", "EXTRACT_CONTENT_ITEM",
                "GENERIC_CONTENT_ITEM", "OPENEHR_CONTENT_ITEM")) {
            assertSame(schema.types.get("HIER_OBJECT_ID"), reference(type, "uid").resolvedType, type);
            assertTrue(schema.types.get(type).effectiveRequired().contains("uid"), type + ".uid is required");
        }
        assertSame(schema.types.get("LOCATABLE"), reference("GENERIC_CONTENT_ITEM", "item").resolvedType);
        assertSame(schema.types.get("X_VERSIONED_OBJECT"), reference("OPENEHR_CONTENT_ITEM", "item").resolvedType);
        assertSame(schema.types.get("Any"), reference("EXTRACT_CONTENT_ITEM", "item").resolvedType);
        assertTrue(schema.types.get("LOCATABLE_REF").effectiveRequired().contains("id"));
    }

    @Test void locatable_ref_id_is_a_uid_based_id() throws Exception {
        String ref = "{'_type':'LOCATABLE_REF','namespace':'local','type':'COMPOSITION'";
        valid(ref + ",'id':" + HIER + "}");
        valid(ref + ",'id':" + VERSION + "}");
        // a GENERIC_ID is an OBJECT_ID, but not a UID_BASED_ID
        invalid(ref + ",'id':{'_type':'GENERIC_ID','value':'x','scheme':'s'}}", "/id/_type TYPE_MISMATCH");
        invalid(ref + "}", " MISSING_REQUIRED");
    }

    @Test void extract_action_request_uid_is_a_hier_object_id() throws Exception {
        String request = "{'_type':'EXTRACT_ACTION_REQUEST'," + NAME + ",'request_id':{'namespace':'local','type':'EXTRACT_REQUEST',"
                + "'id':" + HIER + "},'action':{'value':'a','defining_code':" + CODE + "}";
        valid(request + ",'uid':" + HIER + "}");
        invalid(request + ",'uid':" + VERSION + "}", "/uid/_type TYPE_MISMATCH");
        invalid(request + "}", " MISSING_REQUIRED");
    }

    @Test void generic_content_item_item_is_locatable() throws Exception {
        String item = "{'_type':'GENERIC_CONTENT_ITEM'," + NAME + ",'is_primary':true,'uid':" + HIER + ",'item':";
        valid(item + ELEMENT + "}");
        invalid(item + "{'_type':'CODE_PHRASE','terminology_id':{'value':'x'},'code_string':'1'}}", "/item/_type TYPE_MISMATCH");
    }

    // -- where the schema does not follow the text of the 1.0.2 specification -------

    @Test void object_ref_has_namespace_not_id_namespace() throws Exception {
        String id = ",'type':'PARTY','id':" + HIER;
        valid("{'_type':'OBJECT_REF','namespace':'local'" + id + "}");
        invalid("{'_type':'OBJECT_REF','id_namespace':'local'" + id + "}", " MISSING_REQUIRED", "/id_namespace ADDITIONAL_PROPERTY");
    }

    @Test void party_uid_is_not_redefined_and_may_be_an_object_version_id() throws Exception {
        assertSame(schema.types.get("UID_BASED_ID"), reference("PERSON", "uid").resolvedType);
        assertFalse(schema.types.get("PERSON").effectiveRequired().contains("uid"));
        valid("{'_type':'PERSON'," + NAME + "}");
        valid("{'_type':'PERSON'," + NAME + ",'uid':" + VERSION + "}");
        valid("{'_type':'PERSON'," + NAME + ",'uid':" + HIER + "}");
    }

    @Test void actor_languages_roles_and_party_identities_are_optional_but_not_empty() throws Exception {
        valid("{'_type':'PERSON'," + NAME + "}");
        invalid("{'_type':'PERSON'," + NAME + ",'languages':[]}", "/languages ARRAY_TOO_SHORT");
        invalid("{'_type':'PERSON'," + NAME + ",'roles':[]}", "/roles ARRAY_TOO_SHORT");
        invalid("{'_type':'PERSON'," + NAME + ",'identities':[]}", "/identities ARRAY_TOO_SHORT");
    }

    @Test void item_table_rows_is_a_list_of_clusters() throws Exception {
        String cluster = "{'_type':'CLUSTER'," + NAME + ",'items':[" + ELEMENT + "]}";
        valid("{'_type':'ITEM_TABLE'," + NAME + ",'rows':[" + cluster + "]}");
        invalid("{'_type':'ITEM_TABLE'," + NAME + ",'rows':" + cluster + "}", "/rows TYPE_MISMATCH");
    }

    @Test void element_null_flavour_is_spelled_as_in_the_invariants() throws Exception {
        String flavour = "{'value':'unknown','defining_code':" + CODE + "}";
        valid("{'_type':'ELEMENT'," + NAME + ",'null_flavour':" + flavour + "}");
        invalid("{'_type':'ELEMENT'," + NAME + ",'null_flavor':" + flavour + "}", "/null_flavor ADDITIONAL_PROPERTY");
    }

    @Test void dv_multimedia_size_is_a_required_attribute() throws Exception {
        // a function of DV_ENCAPSULATED in 1.0.2; a stored attribute, 1..1, since 1.0.3 (SPECRM-44)
        String media = "{'_type':'DV_MULTIMEDIA','media_type':" + CODE;
        valid(media + ",'size':10}");
        valid(media + ",'size':10,'integrity_check_algorithm':" + CODE + "}");
        invalid(media + "}", " MISSING_REQUIRED");
        invalid(media + ",'size':'10'}", "/size TYPE_MISMATCH");
    }

    @Test void dv_identifier_issuer_assigner_and_type_are_optional() throws Exception {
        valid("{'_type':'DV_IDENTIFIER','id':'12345'}");
    }
}
