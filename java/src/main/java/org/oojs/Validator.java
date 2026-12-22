package org.oojs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.oojs.model.*;

import java.util.*;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Stateful OOJS instance validator. */
public class Validator {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    /** Document-root members declaring the schema and version (§8.14). */
    public static final String SCHEMA_KEY = "$schema";
    public static final String VERSION_KEY = "$version";

    private final Registry registry;

    /**
     * A regular expression of a {@code pattern}, compiled once (issue #49). The result is the same for every value,
     * because the pattern belongs to the property definition. An invalid pattern is kept too, with its message, so
     * that it is reported as before, at validation time, without compiling it again for each value.
     */
    private static final class CompiledPattern {
        final Pattern regex;
        final String error;

        CompiledPattern(String source) {
            Pattern compiled = null;
            String problem = null;
            try {
                compiled = Pattern.compile(source);
            } catch (PatternSyntaxException e) {
                problem = e.getMessage();
            }
            this.regex = compiled;
            this.error = problem;
        }
    }

    /** The patterns seen by this validator, by source. Bounded by the patterns of the schemas it validates against. */
    private final java.util.concurrent.ConcurrentMap<String, CompiledPattern> patterns =
            new java.util.concurrent.ConcurrentHashMap<>();

    private CompiledPattern pattern(String source) {
        CompiledPattern compiled = patterns.get(source);
        if (compiled == null) {
            compiled = patterns.computeIfAbsent(source, CompiledPattern::new);
        }
        return compiled;
    }
    private final boolean failFast;
    private Map<String, Map<String, Object>> graphIndex = null;

    public Validator(Registry registry) {
        this(registry, false);
    }

    public Validator(Registry registry, boolean failFast) {
        this.registry = registry;
        this.failFast = failFast;
    }

    // ------------------------------------------------------------------
    // Public API
    // ------------------------------------------------------------------

    public List<ValidationError> validate(Object instance, TypeDef targetType, Schema schema) {
        List<ValidationError> errors = new ArrayList<>();
        // Phase 0 (§8.14): the document declares the schema and version it
        // conforms to. Its contents are not validated against a schema it does
        // not claim.
        if (instance instanceof Map && !checkDeclaration((Map<?, ?>) instance, schema, errors)) {
            return errors;
        }
        // Only the types in the schema's scope exist for this validation (§10.5),
        // and that scope stays the same for the whole document.
        Scope scope = registry.scopeOf(schema);
        if (!scope.contains(targetType)) {
            boolean declared = instance instanceof Map && ((Map<?, ?>) instance).containsKey(schema.discriminator);
            errors.add(new ValidationError(declared ? "/" + escape(schema.discriminator) : "",
                    ErrorCode.UNKNOWN_TYPE, "type '" + targetType.name + "' is not defined in schema '"
                            + schema.schemaId + "'"));
            return errors;
        }
        // The document root always requires the discriminator (§7.2).
        validateInstance(instance, targetType, schema, scope, new Trail(""), null, errors);
        return errors;
    }

    public List<ValidationError> validateJson(String text, String targetTypeName, Schema schema) {
        Object instance;
        try {
            instance = MAPPER.readValue(text, Object.class);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("Invalid JSON: " + e.getMessage());
        }
        TypeDef typedef = schema.types.get(targetTypeName);
        if (typedef == null) {
            throw new IllegalArgumentException("Type '" + targetTypeName + "' not found in schema '" + schema.schemaId + "'");
        }
        return validate(instance, typedef, schema);
    }

    @SuppressWarnings("unchecked")
    public List<ValidationError> validateGraphDocument(Map<String, Object> graphDoc, Schema schema) {
        List<ValidationError> errors = new ArrayList<>();
        // Phase 0 (§8.14): declared once on the graph root, for all its objects.
        if (!checkDeclaration(graphDoc, schema, errors)) {
            return errors;
        }
        String discName = schema.discriminator;
        Scope scope = registry.scopeOf(schema);

        // Build $id -> raw-object index from roots and objects.
        Map<String, Map<String, Object>> index = new LinkedHashMap<>();
        Object rawRoots = graphDoc.get("roots");
        if (rawRoots instanceof List) {
            List<?> roots = (List<?>) rawRoots;
            for (Object rootObj : roots) {
                if (!(rootObj instanceof Map)) {
                    continue;
                }
                Map<String, Object> root = (Map<String, Object>) rootObj;
                Object idObj = root.get("$id");
                if (idObj instanceof String) {
                    index.put((String) idObj, root);
                }
            }
        }
        Object rawObjects = graphDoc.get("objects");
        if (rawObjects instanceof Map) {
            Map<?, ?> objects = (Map<?, ?>) rawObjects;
            for (Map.Entry<?, ?> entry : objects.entrySet()) {
                if (!(entry.getValue() instanceof Map)) {
                    continue;
                }
                index.put(String.valueOf(entry.getKey()), (Map<String, Object>) entry.getValue());
            }
        }
        graphIndex = index;

        // Paths are RFC 6901 JSON Pointers into the graph document itself
        // (§8.12.5): a graph document is a plain JSON tree, and $ref-id values
        // are data inside it, so each top-level object has exactly one
        // position under the graph root.
        Map<String, Map<String, Object>> positions = new LinkedHashMap<>();
        if (rawRoots instanceof List) {
            List<?> roots = (List<?>) rawRoots;
            for (int i = 0; i < roots.size(); i++) {
                if (roots.get(i) instanceof Map) {
                    positions.put("/roots/" + i, (Map<String, Object>) roots.get(i));
                }
            }
        }
        if (rawObjects instanceof Map) {
            Map<?, ?> objects = (Map<?, ?>) rawObjects;
            for (Map.Entry<?, ?> entry : objects.entrySet()) {
                if (entry.getValue() instanceof Map) {
                    positions.put("/objects/" + escape(String.valueOf(entry.getKey())),
                            (Map<String, Object>) entry.getValue());
                }
            }
        }

        for (Map.Entry<String, Map<String, Object>> pos : positions.entrySet()) {
            String path = pos.getKey();
            Map<String, Object> raw = pos.getValue();

            // Convert graph-object shape to regular instance shape.
            Map<String, Object> instance = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : raw.entrySet()) {
                String key = entry.getKey();
                if ("$id".equals(key)) {
                    continue;
                }
                if ("$type".equals(key)) {
                    instance.put(discName, entry.getValue());
                    continue;
                }
                instance.put(key, entry.getValue());
            }

            Object discVal = instance.get(discName);
            if (!(discVal instanceof String)) {
                errors.add(new ValidationError(path, ErrorCode.MISSING_DISCRIMINATOR,
                        "graph object missing $type field"));
                continue;
            }
            TypeDef typedef = scope.lookup((String) discVal);
            if (typedef == null) {
                errors.add(new ValidationError(path + "/$type", ErrorCode.UNKNOWN_TYPE,
                        "unknown type '" + discVal + "'"));
                continue;
            }

            // The synthetic instance carries the schema's discriminator key, but
            // the graph object holds "$type": report discriminator errors there.
            validateInstance(instance, typedef, schema, scope, new Trail(path), "$type", null, errors);
        }

        graphIndex = null;
        return errors;
    }

    // ------------------------------------------------------------------
    // Core validation phases (§9.2)
    // ------------------------------------------------------------------

    /**
     * Phase 0 (§8.14, §9.2): checks the document root's {@code $schema} and
     * {@code $version} against the schema validated against. Returns false
     * after reporting an error.
     */
    private boolean checkDeclaration(Map<?, ?> root, Schema schema, List<ValidationError> errors) {
        int before = errors.size();
        if (!root.containsKey(SCHEMA_KEY)) {
            errors.add(new ValidationError("", ErrorCode.MISSING_SCHEMA,
                    "missing schema declaration '" + SCHEMA_KEY + "'"));
        } else if (!schema.schemaId.equals(root.get(SCHEMA_KEY))) {
            errors.add(new ValidationError("/" + SCHEMA_KEY, ErrorCode.SCHEMA_MISMATCH,
                    "document declares schema '" + root.get(SCHEMA_KEY) + "', validating against '"
                            + schema.schemaId + "'"));
        }
        if (!root.containsKey(VERSION_KEY)) {
            errors.add(new ValidationError("", ErrorCode.MISSING_VERSION,
                    "missing version declaration '" + VERSION_KEY + "'"));
        } else if (!schema.version.equals(root.get(VERSION_KEY))) {
            errors.add(new ValidationError("/" + VERSION_KEY, ErrorCode.VERSION_MISMATCH,
                    "document declares version '" + root.get(VERSION_KEY) + "', validating against '"
                            + schema.version + "'"));
        }
        return errors.size() == before;
    }

    private boolean validateInstance(Object instance, TypeDef target, Schema schema, Scope scope,
            Trail path, TypeDef assumed, List<ValidationError> errors) {
        return validateInstance(instance, target, schema, scope, path, schema.discriminator,
                assumed, errors);
    }

    /**
     * @param schema the schema that defines {@code target}; gives the discriminator
     *     name and the open/closed-world setting.
     * @param scope the types of the schema the document is validated against.
     * @param discKey the member name that holds the discriminator in the
     *     document being reported on; used only to build error paths. It is the
     *     schema's discriminator for standalone instances and "$type" for
     *     top-level graph-document objects.
     * @param assumed the type of the object if it has no discriminator (§7.2),
     *     or null if the discriminator is required. Always null for a document
     *     root or a top-level graph object.
     */
    private boolean validateInstance(Object instance, TypeDef target, Schema schema, Scope scope,
            Trail path, String discKey, TypeDef assumed, List<ValidationError> errors) {
        if (!(instance instanceof Map)) {
            errors.add(new ValidationError(path.toString(), ErrorCode.TYPE_MISMATCH, "expected a JSON object"));
            return !failFast;
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> obj = (Map<String, Object>) instance;

        // Phase 1: discriminator resolution
        String discName = schema.discriminator;
        TypeDef concrete;
        if (!obj.containsKey(discName)) {
            if (assumed == null) {
                errors.add(new ValidationError(path.toString(), ErrorCode.MISSING_DISCRIMINATOR,
                        "missing discriminator property '" + discName + "'"));
                return !failFast;
            }
            concrete = assumed;
        } else {
            concrete = resolveDiscriminator(obj.get(discName), discName, path, discKey, target, scope, errors);
            if (concrete == null) return !failFast;
        }

        // Phase 2: required properties. As in JSON Schema, the error is
        // reported at the containing object (the missing member has no
        // location); the property name goes in params.missingProperty.
        for (String reqName : concrete.effectiveRequired()) {
            if (!obj.containsKey(reqName)) {
                errors.add(new ValidationError(path.toString(), ErrorCode.MISSING_REQUIRED,
                        "missing required property '" + reqName + "'",
                        Collections.singletonMap("missingProperty", reqName)));
                if (failFast) return false;
            }
        }

        // Phase 3: property presence + validation
        Map<String, PropertyDef> effectiveProps = concrete.effectiveProperties();
        for (Map.Entry<String, Object> entry : obj.entrySet()) {
            String key = entry.getKey();
            if (key.equals(discName)) continue;
            // The document root's schema and version declaration (§8.14) is
            // metadata, not part of the type's property set.
            if (path.isRoot() && (key.equals(SCHEMA_KEY) || key.equals(VERSION_KEY))) continue;
            if (!effectiveProps.containsKey(key)) {
                if (schema.closedWorld) {
                    errors.add(new ValidationError(path.child(key), ErrorCode.ADDITIONAL_PROPERTY,
                            "unexpected additional property '" + key + "'"));
                    if (failFast) return false;
                }
                continue;
            }
            int mark = path.length();
            path.key(key);
            boolean ok = validateProperty(entry.getValue(), effectiveProps.get(key), schema, scope, path, errors);
            path.reset(mark);
            if (!ok && failFast) return false;
        }

        return true;
    }

    private boolean validateProperty(Object value, PropertyDef prop, Schema schema, Scope scope,
            Trail path, List<ValidationError> errors) {
        if (prop instanceof ArrayProperty) return validateArray(value, (ArrayProperty) prop, schema, scope, path, errors);
        if (prop instanceof PrimitiveProperty) return validatePrimitive(value, (PrimitiveProperty) prop, path, errors);
        if (prop instanceof IdRefProperty) return validateIdRef(value, (IdRefProperty) prop, path, errors);
        if (prop instanceof TypeRefProperty) return validateTypeRef(value, (TypeRefProperty) prop, schema, scope, path, errors);
        return true;
    }

    // -- Array (§9.2 Phase 4, array branch) ------------------------------

    private boolean validateArray(Object value, ArrayProperty prop, Schema schema, Scope scope,
            Trail path, List<ValidationError> errors) {
        if (!(value instanceof List)) {
            errors.add(new ValidationError(path.toString(), ErrorCode.TYPE_MISMATCH, "expected an array"));
            return !failFast;
        }
        List<?> list = (List<?>) value;
        int count = list.size();

        if (count < prop.minItems) {
            errors.add(new ValidationError(path.toString(), ErrorCode.ARRAY_TOO_SHORT,
                    "array has " + count + " item(s), minimum is " + prop.minItems));
            if (failFast) return false;
        }
        if (prop.maxItems != null && count > prop.maxItems) {
            errors.add(new ValidationError(path.toString(), ErrorCode.ARRAY_TOO_LONG,
                    "array has " + count + " item(s), maximum is " + prop.maxItems));
            if (failFast) return false;
        }
        if (prop.uniqueItems) {
            // Items are equal as JSON values (spec §6.6): numbers by mathematical value, objects without regard
            // to the order of their keys.
            Set<Object> seen = new HashSet<>();
            for (Object item : list) {
                if (!seen.add(JsonValues.canonical(item))) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.ARRAY_DUPLICATE_ITEMS, "array items must be unique"));
                    if (failFast) return false;
                    break;
                }
            }
        }
        for (int i = 0; i < list.size(); i++) {
            int mark = path.length();
            path.index(i);
            boolean ok = validateProperty(list.get(i), prop.items, schema, scope, path, errors);
            path.reset(mark);
            if (!ok && failFast) return false;
        }
        return true;
    }

    // -- Primitive (§9.3) ------------------------------------------------

    private boolean validatePrimitive(Object value, PrimitiveProperty prop,
            Trail path, List<ValidationError> errors) {
        if (!jsonKindMatches(value, prop.kind)) {
            errors.add(new ValidationError(path.toString(), ErrorCode.TYPE_MISMATCH,
                    "expected " + prop.kind + ", got " + jsonTypeName(value)));
            return !failFast;
        }

        if ("integer".equals(prop.kind) && value instanceof Double) {
            double d = (Double) value;
            if (d != Math.floor(d) || Double.isInfinite(d)) {
                errors.add(new ValidationError(path.toString(), ErrorCode.NOT_INTEGER, "value must be an integer (no fractional part)"));
                if (failFast) return false;
            }
        }

        if ("string".equals(prop.kind)) {
            String s = (String) value;
            int length = s.codePointCount(0, s.length());
            if (prop.minLength != null && length < prop.minLength) {
                errors.add(new ValidationError(path.toString(), ErrorCode.STRING_TOO_SHORT,
                        "string length " + length + " < minLength " + prop.minLength));
                if (failFast) return false;
            }
            if (prop.maxLength != null && length > prop.maxLength) {
                errors.add(new ValidationError(path.toString(), ErrorCode.STRING_TOO_LONG,
                        "string length " + length + " > maxLength " + prop.maxLength));
                if (failFast) return false;
            }
            if (prop.pattern != null) {
                CompiledPattern compiled = pattern(prop.pattern);
                if (compiled.error != null) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.PATTERN_MISMATCH,
                            "invalid pattern '" + prop.pattern + "': " + compiled.error));
                    if (failFast) return false;
                } else if (!compiled.regex.matcher(s).find()) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.PATTERN_MISMATCH,
                            "value does not match pattern '" + prop.pattern + "'"));
                    if (failFast) return false;
                }
            }
            if (prop.enumValues != null && !prop.enumValues.contains(value)) {
                errors.add(new ValidationError(path.toString(), ErrorCode.ENUM_MISMATCH,
                        "value '" + value + "' not in enum " + prop.enumValues));
                if (failFast) return false;
            }
        } else if ("integer".equals(prop.kind) || "number".equals(prop.kind)) {
            double num = ((Number) value).doubleValue();
            if (prop.minimum != null && num < prop.minimum) {
                errors.add(new ValidationError(path.toString(), ErrorCode.BELOW_MINIMUM,
                        "value " + value + " < minimum " + prop.minimum));
                if (failFast) return false;
            }
            if (prop.maximum != null && num > prop.maximum) {
                errors.add(new ValidationError(path.toString(), ErrorCode.ABOVE_MAXIMUM,
                        "value " + value + " > maximum " + prop.maximum));
                if (failFast) return false;
            }
            if (prop.exclusiveMinimum != null && num <= prop.exclusiveMinimum) {
                errors.add(new ValidationError(path.toString(), ErrorCode.BELOW_EXCLUSIVE_MINIMUM,
                        "value " + value + " must be > " + prop.exclusiveMinimum));
                if (failFast) return false;
            }
            if (prop.exclusiveMaximum != null && num >= prop.exclusiveMaximum) {
                errors.add(new ValidationError(path.toString(), ErrorCode.ABOVE_EXCLUSIVE_MAXIMUM,
                        "value " + value + " must be < " + prop.exclusiveMaximum));
                if (failFast) return false;
            }
            if (prop.multipleOf != null) {
                double remainder = Math.abs(num) % prop.multipleOf;
                double rounded = Math.round(remainder * 1e10) / 1e10;
                if (rounded != 0.0 && rounded != prop.multipleOf) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.NOT_MULTIPLE_OF,
                            "value " + value + " is not a multiple of " + prop.multipleOf));
                    if (failFast) return false;
                }
            }
            if (prop.enumValues != null) {
                boolean found = false;
                for (Object ev : prop.enumValues) {
                    if (ev instanceof Number && JsonValues.sameNumber((Number) ev, (Number) value)) { found = true; break; }
                }
                if (!found) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.ENUM_MISMATCH,
                            "value " + value + " not in enum " + prop.enumValues));
                    if (failFast) return false;
                }
            }
        }
        return true;
    }

    // -- Id reference (§9.2 Phase 4, id-ref branch) ----------------------

    private boolean validateIdRef(Object value, IdRefProperty prop, Trail path, List<ValidationError> errors) {
        if (!(value instanceof String)) {
            errors.add(new ValidationError(path.toString(), ErrorCode.TYPE_MISMATCH,
                    "expected a string id for refType '" + prop.typeName + "', got " + jsonTypeName(value)));
            return !failFast;
        }
        String s = (String) value;
        int length = s.codePointCount(0, s.length());
        if (prop.minLength != null && length < prop.minLength) {
            errors.add(new ValidationError(path.toString(), ErrorCode.STRING_TOO_SHORT,
                    "string length " + length + " < minLength " + prop.minLength));
            if (failFast) return false;
        }
        if (prop.maxLength != null && length > prop.maxLength) {
            errors.add(new ValidationError(path.toString(), ErrorCode.STRING_TOO_LONG,
                    "string length " + length + " > maxLength " + prop.maxLength));
            if (failFast) return false;
        }
        if (prop.pattern != null) {
            CompiledPattern compiled = pattern(prop.pattern);
            boolean matched;
            if (compiled.error != null) {
                errors.add(new ValidationError(path.toString(), ErrorCode.PATTERN_MISMATCH,
                        "invalid pattern '" + prop.pattern + "': " + compiled.error));
                if (failFast) return false;
                matched = true;
            } else {
                matched = compiled.regex.matcher(s).find();
            }
            if (!matched) {
                errors.add(new ValidationError(path.toString(), ErrorCode.PATTERN_MISMATCH,
                        "value does not match pattern '" + prop.pattern + "'"));
                if (failFast) return false;
            }
        }
        return true;
    }

    // -- Type reference (§9.2 Phase 4, type-ref branch) ------------------

    private boolean validateTypeRef(Object value, TypeRefProperty prop, Schema schema, Scope scope,
            Trail path, List<ValidationError> errors) {
        // Graph-document mode: { "$ref-id": "..." } references another top-level
        // graph object. We type-check the referenced object's $type and avoid
        // recursive inline validation so cycles terminate naturally.
        if (graphIndex != null && value instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> maybeRef = (Map<String, Object>) value;
            if (maybeRef.size() == 1 && maybeRef.containsKey("$ref-id")) {
                Object refIdObj = maybeRef.get("$ref-id");
                if (!(refIdObj instanceof String)) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.TYPE_MISMATCH, "$ref-id must be a string"));
                    return !failFast;
                }
                String refId = (String) refIdObj;
                Map<String, Object> target = graphIndex.get(refId);
                if (target == null) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.UNRESOLVED_REFERENCE,
                            "unresolved $ref-id '" + refId + "'"));
                    return !failFast;
                }
                Object targetTypeNameObj = target.get("$type");
                if (!(targetTypeNameObj instanceof String)) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.MISSING_DISCRIMINATOR,
                            "referenced object missing $type"));
                    return !failFast;
                }
                String targetTypeName = (String) targetTypeNameObj;
                TypeDef targetTypedef = scope.lookup(targetTypeName);
                TypeDef refTypedef = prop.resolvedType;
                if (targetTypedef == null || refTypedef == null) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.UNKNOWN_TYPE,
                            "cannot resolve type '" + prop.typeName + "'"));
                    return !failFast;
                }
                if (!targetTypedef.isSubtypeOf(refTypedef)) {
                    errors.add(new ValidationError(path.toString(), ErrorCode.TYPE_MISMATCH,
                            "type '" + targetTypeName + "' is not a subtype of '" + prop.typeName + "'"));
                    return !failFast;
                }
                return true;
            }
        }

        if (!(value instanceof Map)) {
            errors.add(new ValidationError(path.toString(), ErrorCode.TYPE_MISMATCH, "expected a JSON object for type reference"));
            return !failFast;
        }

        // resolvedType is guaranteed non-null by eager registry resolution (§A.3).
        // A null here indicates a schema that bypassed the registry load path.
        TypeDef refTypedef = prop.resolvedType;
        if (refTypedef == null) {
            errors.add(new ValidationError(path.toString(), ErrorCode.UNKNOWN_TYPE,
                    "type reference '" + prop.typeName + "' was not resolved at load time"));
            return !failFast;
        }

        Schema refSchema = registry.getSchema(refTypedef.schemaId);
        if (refSchema == null) refSchema = schema;
        // §7.2: an embedded object may omit the discriminator when the property
        // declares an assumed type, or when its declared type is concrete and
        // has no subtypes, which makes it the only possible type.
        TypeDef assumed = prop.resolvedAssumedType;
        if (assumed == null && !refTypedef.abstractType && !scope.hasSubtypes(refTypedef)) {
            assumed = refTypedef;
        }
        return validateInstance(value, refTypedef, refSchema, scope, path, assumed, errors);
    }

    /**
     * Phase 1 dispatch for a present discriminator (§7.5): returns the concrete
     * type, or null after reporting an error.
     */
    private TypeDef resolveDiscriminator(Object discVal, String discName, Trail path, String discKey,
            TypeDef target, Scope scope, List<ValidationError> errors) {
        if (!(discVal instanceof String)) {
            errors.add(new ValidationError(path.child(discKey), ErrorCode.INVALID_DISCRIMINATOR_TYPE,
                    "discriminator property '" + discName + "' must be a string"));
            return null;
        }
        String discStr = (String) discVal;
        TypeDef concrete = scope.lookup(discStr);
        if (concrete == null) {
            errors.add(new ValidationError(path.child(discKey), ErrorCode.UNKNOWN_TYPE,
                    "unknown type '" + discStr + "'"));
            return null;
        }
        if (concrete.abstractType) {
            errors.add(new ValidationError(path.child(discKey), ErrorCode.ABSTRACT_TYPE,
                    "type '" + discStr + "' is abstract and cannot be instantiated"));
            return null;
        }
        if (!concrete.isSubtypeOf(target)) {
            errors.add(new ValidationError(path.child(discKey), ErrorCode.TYPE_MISMATCH,
                    "type '" + discStr + "' is not a subtype of '" + target.name + "'"));
            return null;
        }
        return concrete;
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static boolean jsonKindMatches(Object value, String kind) {
        switch (kind) {
            case "null":    return value == null;
            case "boolean": return value instanceof Boolean;
            case "string":  return value instanceof String;
            case "integer": return value instanceof Integer || value instanceof Long || value instanceof Double;
            case "number":  return value instanceof Integer || value instanceof Long || value instanceof Double;
            default:        return false;
        }
    }

    private static String jsonTypeName(Object value) {
        if (value == null)             return "null";
        if (value instanceof Boolean)  return "boolean";
        if (value instanceof String)   return "string";
        if (value instanceof Integer || value instanceof Long) return "integer";
        if (value instanceof Double || value instanceof Float) return "number";
        if (value instanceof List)     return "array";
        if (value instanceof Map)      return "object";
        return value.getClass().getSimpleName();
    }

    /**
     * The path of the value being validated, as an RFC 6901 JSON Pointer. It is one buffer for the whole
     * validation: a step is appended on the way down and removed on the way up, and a string is built only when an
     * error is reported (issue #50), so a valid document builds none.
     */
    private static final class Trail {
        private final StringBuilder sb;

        Trail(String initial) {
            sb = new StringBuilder(initial.length() + 64).append(initial);
        }

        int length() { return sb.length(); }

        boolean isRoot() { return sb.length() == 0; }

        void key(String key) {
            sb.append('/');
            for (int i = 0; i < key.length(); i++) {
                char c = key.charAt(i);
                if (c == '~') sb.append("~0");
                else if (c == '/') sb.append("~1");
                else sb.append(c);
            }
        }

        void index(int index) { sb.append('/').append(index); }

        void reset(int length) { sb.setLength(length); }

        /** The path of a member of this value, without moving the trail. */
        String child(String key) {
            int mark = sb.length();
            key(key);
            String child = sb.toString();
            sb.setLength(mark);
            return child;
        }

        @Override public String toString() { return sb.toString(); }
    }

    private static String escape(String token) {
        return token.replace("~", "~0").replace("/", "~1");
    }
}
