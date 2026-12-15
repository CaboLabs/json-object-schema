package org.oojs;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.oojs.model.Schema;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/** §9.1, §9.2: error paths are RFC 6901 JSON Pointers; the instance root is "". */
class ErrorPathTest extends TestHelpers {

    private Registry r;
    private Schema schema;

    @BeforeEach void setUp() {
        r = new Registry();
        schema = r.loadJson(("{'$oojs':'1.0','$version':'1.0.0','$id':'https://example.org/schemas/paths','types':{"
                + "'Pet':{'properties':{'name':{'type':'string'},'age':{'type':'integer'}},'required':['name']},"
                + "'Owner':{'properties':{'age':{'type':'integer'},'pet':{'type':'Pet'},"
                + "'pets':{'type':'array','items':{'type':'Pet'}}},'required':['age']}}}").replace('\'', '"'));
    }

    private List<ValidationError> errors(String instance) {
        return new Validator(r).validateJson(declaredJson(instance.replace('\'', '"'), schema), "Owner", schema);
    }

    private List<String> paths(String instance) {
        return errors(instance).stream().map(e -> e.path).collect(Collectors.toList());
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

    // #13: as in JSON Schema, MISSING_REQUIRED is reported at the containing
    // object and the property name is given in params.missingProperty (§9.2).
    @Test void missing_required_at_root_points_to_containing_object() {
        List<ValidationError> errs = errors("{'_type':'Owner'}");
        assertEquals(List.of(""), errs.stream().map(e -> e.path).collect(Collectors.toList()));
        assertEquals(Map.of("missingProperty", "age"), errs.get(0).params);
    }

    @Test void missing_required_nested_points_to_containing_object() {
        List<ValidationError> errs = errors("{'_type':'Owner','age':1,'pet':{'_type':'Pet'}}");
        assertEquals(List.of("/pet"), errs.stream().map(e -> e.path).collect(Collectors.toList()));
        assertEquals(Map.of("missingProperty", "name"), errs.get(0).params);
    }
}
