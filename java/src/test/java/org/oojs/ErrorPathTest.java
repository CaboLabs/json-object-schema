package org.oojs;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** §9.1, §9.2: error paths are RFC 6901 JSON Pointers; the instance root is "". */
class ErrorPathTest extends TestHelpers {

    private Registry r;
    private Schema schema;

    @BeforeEach void setUp() {
        r = new Registry();
        schema = r.loadJson(("{'$oojs':'1.0','$id':'https://example.org/schemas/paths','types':{"
                + "'Pet':{'properties':{'name':{'type':'string'},'age':{'type':'integer'}},'required':['name']},"
                + "'Owner':{'properties':{'age':{'type':'integer'},'pet':{'type':'Pet'},"
                + "'pets':{'type':'array','items':{'type':'Pet'}}},'required':['age']}}}").replace('\'', '"'));
    }

    private List<String> paths(String instance) {
        return new Validator(r)
                .validateJson(instance.replace('\'', '"'), "Owner", schema)
                .stream().map(e -> e.path).collect(Collectors.toList());
    }

    @Test void root_error_path_is_empty_string() {
        assertEquals(List.of(""), paths("{'age':1}"));
    }

    @Test void root_property_path() {
        assertEquals(List.of("/age"), paths("{'_type':'Owner','age':'x'}"));
    }

    @Test void nested_property_path() {
        assertEquals(List.of("/pet/age"),
                paths("{'_type':'Owner','age':1,'pet':{'_type':'Pet','name':'a','age':'x'}}"));
    }

    @Test void array_item_path() {
        assertEquals(List.of("/pets/0/age"),
                paths("{'_type':'Owner','age':1,'pets':[{'_type':'Pet','name':'a','age':'x'}]}"));
    }

    @Test void missing_required_at_root_points_to_property() {
        assertEquals(List.of("/age"), paths("{'_type':'Owner'}"));
    }

    @Test void missing_required_nested_points_to_property() {
        assertEquals(List.of("/pet/name"), paths("{'_type':'Owner','age':1,'pet':{'_type':'Pet'}}"));
    }
}
