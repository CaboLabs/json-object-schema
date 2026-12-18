package org.oojs;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.oojs.model.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Holds loaded schemas. Schemas are isolated from each other: a schema cannot
 * reference another one, and type lookups are made within one schema (§10.5).
 */
public class Registry {

    private static final Pattern TYPE_NAME_RE = Pattern.compile("^[A-Z][A-Za-z0-9_]*$");
    private static final Pattern PROP_NAME_RE = Pattern.compile("^[a-z_][A-Za-z0-9_]*$");
    /** Strict MAJOR.MINOR.PATCH: decimal numbers without leading zeros, no suffix (§4.7). */
    public static final Pattern VERSION_RE = Pattern.compile("^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)$");
    private static final Set<String> PRIMITIVE_TYPES = new HashSet<>(
            Arrays.asList("string", "integer", "number", "boolean", "null"));
    private static final Set<String> RESERVED_TYPE_NAMES = new HashSet<>(
            Arrays.asList("string", "integer", "number", "boolean", "null", "array"));
    /** Members that belong to one file of a schema; every other member is schema metadata. */
    private static final Set<String> FILE_MEMBERS = new HashSet<>(
            Arrays.asList("package", "imports", "types"));

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Loaded schemas by $id. Lookups do not lock, so validations can run while another
     * thread loads or unloads a schema; loading and unloading are serialized.
     */
    private final Map<String, org.oojs.model.Schema> schemas = new ConcurrentHashMap<>();
    /** Scope of each loaded schema, by $id. */
    private final Map<String, Scope> scopes = new ConcurrentHashMap<>();

    // ------------------------------------------------------------------
    // Loading
    // ------------------------------------------------------------------

    /** One file of a schema being loaded. */
    private static final class SchemaFile {
        final Map<String, Object> data;
        final String source;
        String packageName = null;
        Set<String> imports = Collections.emptySet();
        final Map<String, TypeDef> types = new LinkedHashMap<>();

        SchemaFile(Map<String, Object> data, String source) {
            this.data = data;
            this.source = source;
        }
    }

    /**
     * Loads a schema from a file. If the schema is made of several packages, {@code path}
     * can be any of its files: the other files are read from its {@code packages}.
     */
    public org.oojs.model.Schema loadFile(String path) {
        Map<String, Object> data = readFile(Paths.get(path), path);
        if (!data.containsKey("packages")) {
            return load(Collections.singletonList(new SchemaFile(data, path)));
        }

        Map<String, String> packages = parsePackages(data, path);
        String own = parsePackageName(data, packages, path);
        Path start = Paths.get(path).toAbsolutePath().normalize();
        Path listed = Paths.get(packages.get(own)).normalize();
        if (!start.endsWith(listed)) {
            throw new SchemaError(path + ": declares package '" + own + "', which 'packages' lists as '"
                    + packages.get(own) + "'");
        }
        // Listed paths are relative to the schema's directory: this file's location
        // without its own entry.
        Path dir = start;
        for (int i = 0; i < listed.getNameCount(); i++) dir = dir.getParent();

        List<SchemaFile> files = new ArrayList<>();
        for (Map.Entry<String, String> entry : packages.entrySet()) {
            if (entry.getKey().equals(own)) {
                files.add(new SchemaFile(data, path));
                continue;
            }
            Path file = dir.resolve(entry.getValue());
            if (!Files.isRegularFile(file)) {
                throw new SchemaError(path + ": file '" + entry.getValue() + "' of package '" + entry.getKey()
                        + "' not found in " + dir);
            }
            Map<String, Object> fileData = readFile(file, file.toString());
            Object declared = fileData.get("package");
            if (!entry.getKey().equals(declared)) {
                throw new SchemaError(file + ": is listed as package '" + entry.getKey()
                        + "' but declares package '" + declared + "'");
            }
            files.add(new SchemaFile(fileData, file.toString()));
        }
        return load(files);
    }

    /** Loads a single-file schema from JSON text. */
    public org.oojs.model.Schema loadJson(String text) {
        return load(Collections.singletonList(new SchemaFile(parseJson(text, "<string>"), "<string>")));
    }

    /** Loads a single-file schema. */
    public org.oojs.model.Schema loadMap(Map<String, Object> data) {
        return load(Collections.singletonList(new SchemaFile(data, "<dict>")));
    }

    /**
     * Loads a schema from all its files, already parsed, in any order. Use this when
     * the files do not come from the file system.
     */
    public org.oojs.model.Schema loadMaps(Collection<Map<String, Object>> files) {
        if (files.isEmpty()) {
            throw new SchemaError("<dict>: no schema files to load");
        }
        List<SchemaFile> list = new ArrayList<>();
        for (Map<String, Object> data : files) {
            Object pkg = data.get("package");
            list.add(new SchemaFile(data, pkg != null ? "<dict:" + pkg + ">" : "<dict>"));
        }
        return load(list);
    }

    private Map<String, Object> readFile(Path path, String source) {
        String text;
        try {
            text = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new SchemaError("Cannot read file: " + source);
        }
        return parseJson(text, source);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String text, String source) {
        try {
            return MAPPER.readValue(text, Map.class);
        } catch (JsonProcessingException e) {
            throw new SchemaError(source + ": invalid JSON: " + e.getMessage());
        }
    }

    private Map<String, String> parsePackages(Map<String, Object> data, String source) {
        Object raw = data.get("packages");
        if (!(raw instanceof Map) || ((Map<?, ?>) raw).isEmpty()) {
            throw new SchemaError(source + ": 'packages' must be a non-empty object");
        }
        Map<String, String> packages = new LinkedHashMap<>();
        Set<Path> paths = new HashSet<>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) raw).entrySet()) {
            String name = String.valueOf(entry.getKey());
            if (!PROP_NAME_RE.matcher(name).matches()) {
                throw new SchemaError(source + ": package name '" + name + "' violates naming rules");
            }
            Object value = entry.getValue();
            if (!(value instanceof String) || ((String) value).isEmpty()) {
                throw new SchemaError(source + ": file of package '" + name + "' must be a non-empty string");
            }
            String file = (String) value;
            if (file.startsWith("/") || file.contains("\\") || file.contains(":")
                    || Arrays.asList(file.split("/", -1)).stream()
                            .anyMatch(s -> s.isEmpty() || s.equals(".") || s.equals(".."))) {
                throw new SchemaError(source + ": file of package '" + name + "' must be a relative path "
                        + "without '.' or '..' segments, got '" + file + "'");
            }
            if (!paths.add(Paths.get(file))) {
                throw new SchemaError(source + ": file '" + file + "' is listed for more than one package");
            }
            packages.put(name, file);
        }
        return packages;
    }

    private String parsePackageName(Map<String, Object> data, Map<String, String> packages, String source) {
        if (!data.containsKey("package")) {
            throw new SchemaError(source + ": missing required field 'package'");
        }
        Object name = data.get("package");
        if (!(name instanceof String) || !packages.containsKey(name)) {
            throw new SchemaError(source + ": package '" + name + "' is not listed in 'packages'");
        }
        return (String) name;
    }

    private Set<String> parseImports(Map<String, Object> data, Map<String, String> packages, String source) {
        if (!data.containsKey("imports")) return Collections.emptySet();
        Object raw = data.get("imports");
        if (!(raw instanceof List)) {
            throw new SchemaError(source + ": 'imports' must be an array of package names of this schema");
        }
        Set<String> imports = new LinkedHashSet<>();
        for (Object name : (List<?>) raw) {
            if (!(name instanceof String) || !packages.containsKey(name)) {
                throw new SchemaError(source + ": 'imports' entry '" + name
                        + "' is not a package of this schema");
            }
            if (!imports.add((String) name)) {
                throw new SchemaError(source + ": 'imports' lists '" + name + "' more than once");
            }
        }
        return imports;
    }

    /** Loads one schema, from all its files. Nothing is registered unless all of it loads. */
    @SuppressWarnings("unchecked")
    private synchronized org.oojs.model.Schema load(List<SchemaFile> files) {
        SchemaFile first = files.get(0);
        Map<String, Object> data = first.data;
        String source = first.source;

        // $oojs version
        if (!data.containsKey("$oojs")) {
            throw new SchemaError(source + ": missing required field '$oojs'");
        }
        Object oojs = data.get("$oojs");
        if (!"1.0".equals(oojs)) {
            throw new SchemaError(source + ": unsupported $oojs version '" + oojs + "'");
        }

        // $id
        if (!data.containsKey("$id")) {
            throw new SchemaError(source + ": missing required field '$id'");
        }
        Object idObj = data.get("$id");
        if (!(idObj instanceof String) || ((String) idObj).isEmpty()) {
            throw new SchemaError(source + ": '$id' must be a non-empty string");
        }
        String schemaId = (String) idObj;

        // $version (§4.7)
        if (!data.containsKey("$version")) {
            throw new SchemaError(source + ": missing required field '$version'");
        }
        Object versionObj = data.get("$version");
        if (!(versionObj instanceof String) || !VERSION_RE.matcher((String) versionObj).matches()) {
            throw new SchemaError(source + ": '$version' must be a MAJOR.MINOR.PATCH string, got '" + versionObj + "'");
        }
        String version = (String) versionObj;

        Map<String, String> packages = data.containsKey("packages")
                ? parsePackages(data, source) : Collections.emptyMap();

        // Idempotent reload. Each released version has its own $id (§4.3), so
        // the same $id with a different $version is never a reload, and neither
        // is the same $id with other packages.
        if (schemas.containsKey(schemaId)) {
            org.oojs.model.Schema existing = schemas.get(schemaId);
            if (!existing.version.equals(version)) {
                throw new SchemaError(source + ": schema '" + schemaId + "' is already loaded with $version '"
                        + existing.version + "'; a different version must have a different $id");
            }
            if (!existing.packages.equals(packages)) {
                throw new SchemaError(source + ": schema '" + schemaId + "' is already loaded with packages "
                        + existing.packages + "; packages cannot be added to or removed from a loaded schema");
            }
            return existing;
        }

        // discriminator
        Object discObj = data.getOrDefault("discriminator", "_type");
        if (!(discObj instanceof String) || ((String) discObj).isEmpty()) {
            throw new SchemaError(source + ": 'discriminator' must be a non-empty string");
        }
        String discriminator = (String) discObj;

        if (packages.isEmpty()) {
            if (files.size() > 1) {
                throw new SchemaError(source + ": a schema made of several files must declare 'packages'");
            }
            for (String member : Arrays.asList("package", "imports")) {
                if (data.containsKey(member)) {
                    throw new SchemaError(source + ": '" + member + "' requires the schema to declare 'packages'");
                }
            }
        } else {
            checkFiles(files, packages);
        }

        boolean closedWorld = !Boolean.TRUE.equals(data.get("additionalProperties"));
        org.oojs.model.Schema schema = new org.oojs.model.Schema(
                "1.0", schemaId, version,
                data.getOrDefault("title", "").toString(),
                data.getOrDefault("description", "").toString(),
                discriminator, closedWorld);
        schema.packages = Collections.unmodifiableMap(packages);

        // All files are parsed before any reference is resolved, so the order of
        // the files does not matter and packages can import each other.
        Map<String, SchemaFile> byPackage = new HashMap<>();
        Map<String, Integer> nameCount = new HashMap<>();
        for (SchemaFile file : files) {
            parseTypes(schema, file);
            byPackage.put(file.packageName, file);
            for (String name : file.types.keySet()) nameCount.merge(name, 1, Integer::sum);
        }
        for (SchemaFile file : files) {
            for (TypeDef type : file.types.values()) {
                schema.types.put(nameCount.get(type.name) > 1 ? file.packageName + "." + type.name : type.name, type);
            }
        }

        resolveHierarchy(files, byPackage);
        for (SchemaFile file : files) {
            resolvePropertyTypeRefs(file, byPackage);
        }
        Set<TypeDef> supertypes = Collections.newSetFromMap(new IdentityHashMap<>());
        for (TypeDef type : schema.types.values()) {
            if (type.supertype != null) supertypes.add(type.supertype);
        }
        for (SchemaFile file : files) {
            checkTypes(file);
            checkAssumedTypes(file, supertypes);
        }

        // The load is complete: from here the types do not change, so their effective sets are kept.
        for (TypeDef type : schema.types.values()) type.freeze();

        // Also checks that discriminator values are unique in the schema (§7.4).
        Scope scope = Scope.of(schema);
        scopes.put(schemaId, scope);
        schemas.put(schemaId, schema);
        return schema;
    }

    /** Checks that the files are exactly the packages of one schema, with identical metadata. */
    private void checkFiles(List<SchemaFile> files, Map<String, String> packages) {
        Map<String, Object> metadata = metadataOf(files.get(0).data);
        Set<String> seen = new HashSet<>();
        for (SchemaFile file : files) {
            Map<String, Object> other = metadataOf(file.data);
            Set<String> members = new LinkedHashSet<>(metadata.keySet());
            members.addAll(other.keySet());
            for (String member : members) {
                if (metadata.containsKey(member) != other.containsKey(member)
                        || !Objects.equals(metadata.get(member), other.get(member))) {
                    throw new SchemaError(file.source + ": schema metadata '" + member + "' differs from "
                            + files.get(0).source + " (" + other.get(member) + " vs " + metadata.get(member)
                            + "); it must be identical in all the files of a schema");
                }
            }
            file.packageName = parsePackageName(file.data, packages, file.source);
            if (!seen.add(file.packageName)) {
                throw new SchemaError(file.source + ": package '" + file.packageName + "' is declared by more than one file");
            }
            file.imports = parseImports(file.data, packages, file.source);
        }
        for (String name : packages.keySet()) {
            if (!seen.contains(name)) {
                throw new SchemaError(files.get(0).source + ": the file of package '" + name + "' ('"
                        + packages.get(name) + "') is missing");
            }
        }
    }

    private Map<String, Object> metadataOf(Map<String, Object> data) {
        Map<String, Object> metadata = new LinkedHashMap<>(data);
        metadata.keySet().removeAll(FILE_MEMBERS);
        return metadata;
    }

    @SuppressWarnings("unchecked")
    private void parseTypes(org.oojs.model.Schema schema, SchemaFile file) {
        String source = file.source;
        if (!file.data.containsKey("types")) {
            throw new SchemaError(source + ": missing required field 'types'");
        }
        Object rawTypesObj = file.data.get("types");
        if (!(rawTypesObj instanceof Map) || ((Map<?, ?>) rawTypesObj).isEmpty()) {
            throw new SchemaError(source + ": 'types' must be a non-empty object");
        }
        for (Map.Entry<String, Object> entry : ((Map<String, Object>) rawTypesObj).entrySet()) {
            String typeName = entry.getKey();
            if (RESERVED_TYPE_NAMES.contains(typeName)) {
                throw new SchemaError(source + ": '" + typeName + "' is a reserved name");
            }
            if (!TYPE_NAME_RE.matcher(typeName).matches()) {
                throw new SchemaError(source + ": type name '" + typeName + "' violates naming rules");
            }
            if (!(entry.getValue() instanceof Map)) {
                throw new SchemaError(source + ": type '" + typeName + "' definition must be a JSON object");
            }
            TypeDef typedef = parseType(typeName, (Map<String, Object>) entry.getValue(), schema, source);
            typedef.packageName = file.packageName;
            if (typedef.ownProperties.containsKey(schema.discriminator)) {
                throw new SchemaError(source + ": type '" + typeName + "' declares property '"
                        + schema.discriminator + "' which collides with the schema discriminator");
            }
            file.types.put(typeName, typedef);
        }
    }

    /** Checks that need the hierarchy to be resolved. */
    private void checkTypes(SchemaFile file) {
        String source = file.source;
        for (Map.Entry<String, TypeDef> entry : file.types.entrySet()) {
            String typeName = entry.getKey();
            TypeDef typedef = entry.getValue();
            for (String req : typedef.ownRequired) {
                if (!typedef.ownProperties.containsKey(req)) {
                    throw new SchemaError(source + ": type '" + typeName + "' lists '" + req
                            + "' in 'required' but it is not declared in own 'properties'");
                }
            }
            Map<String, PropertyDef> inherited = typedef.supertype != null
                    ? typedef.supertype.effectiveProperties() : Collections.<String, PropertyDef>emptyMap();
            List<String> overlap = new ArrayList<>();
            for (Map.Entry<String, PropertyDef> own : typedef.ownProperties.entrySet()) {
                String prop = own.getKey();
                boolean redefines = typedef.ownRedefines.contains(prop);
                PropertyDef base = inherited.get(prop);
                if (base == null) {
                    if (redefines) {
                        throw new SchemaError(source + ": type '" + typeName + "' property '" + prop
                                + "' has 'redefines' but no supertype declares it");
                    }
                    continue;
                }
                if (!redefines) {
                    overlap.add(prop);
                    continue;
                }
                String problem = narrowingProblem(base, own.getValue());
                if (problem != null) {
                    throw new SchemaError(source + ": type '" + typeName + "' property '" + prop
                            + "' does not narrow the inherited definition: " + problem);
                }
                if (typedef.ownRequired.contains(prop) && typedef.supertype.effectiveRequired().contains(prop)) {
                    throw new SchemaError(source + ": type '" + typeName + "' lists '" + prop
                            + "' in 'required' but it is already required by a supertype");
                }
            }
            if (!overlap.isEmpty()) {
                Collections.sort(overlap);
                throw new SchemaError(source + ": type '" + typeName + "' redeclares inherited properties: "
                        + overlap + " (add \"redefines\": true to narrow an inherited property)");
            }
        }
    }

    // ------------------------------------------------------------------
    // Property redefinition (§6.5)
    // ------------------------------------------------------------------

    /**
     * Checks that {@code over} only restricts {@code base}, so that every value valid for
     * {@code over} is valid for {@code base}. Returns a description of the first problem, or null.
     */
    private static String narrowingProblem(PropertyDef base, PropertyDef over) {
        if (base instanceof PrimitiveProperty && over instanceof PrimitiveProperty) {
            return primitiveProblem((PrimitiveProperty) base, (PrimitiveProperty) over);
        }
        if (base instanceof TypeRefProperty && over instanceof TypeRefProperty) {
            TypeRefProperty b = (TypeRefProperty) base, o = (TypeRefProperty) over;
            if (!o.resolvedType.isSubtypeOf(b.resolvedType)) {
                return "type '" + o.typeName + "' is not '" + b.typeName + "' or one of its subtypes";
            }
            if (b.resolvedAssumedType != o.resolvedAssumedType) {
                return b.resolvedAssumedType == null
                        ? "'assumedType' cannot be added" : "'assumedType' must be kept as '" + b.assumedTypeName + "'";
            }
            return null;
        }
        if (base instanceof IdRefProperty && over instanceof IdRefProperty) {
            IdRefProperty b = (IdRefProperty) base, o = (IdRefProperty) over;
            if (!o.resolvedType.isSubtypeOf(b.resolvedType)) {
                return "refType '" + o.typeName + "' is not '" + b.typeName + "' or one of its subtypes";
            }
            return stringProblem(b.minLength, b.maxLength, b.pattern, null, o.minLength, o.maxLength, o.pattern, null);
        }
        if (base instanceof ArrayProperty && over instanceof ArrayProperty) {
            ArrayProperty b = (ArrayProperty) base, o = (ArrayProperty) over;
            if (o.minItems < b.minItems) return "'minItems' is lower than the inherited " + b.minItems;
            if (b.maxItems != null && (o.maxItems == null || o.maxItems > b.maxItems)) {
                return "'maxItems' must be at most the inherited " + b.maxItems;
            }
            if (b.uniqueItems && !o.uniqueItems) return "'uniqueItems' cannot be removed";
            String items = narrowingProblem(b.items, o.items);
            return items == null ? null : "items: " + items;
        }
        return "the kind of property changes from " + kindOf(base) + " to " + kindOf(over);
    }

    private static String kindOf(PropertyDef p) {
        if (p instanceof PrimitiveProperty) return "primitive '" + ((PrimitiveProperty) p).kind + "'";
        if (p instanceof TypeRefProperty) return "type '" + ((TypeRefProperty) p).typeName + "'";
        if (p instanceof IdRefProperty) return "id reference";
        return "array";
    }

    private static String primitiveProblem(PrimitiveProperty b, PrimitiveProperty o) {
        boolean sameKind = b.kind.equals(o.kind) || ("number".equals(b.kind) && "integer".equals(o.kind));
        if (!sameKind) return "the kind of property changes from " + kindOf(b) + " to " + kindOf(o);
        String s = stringProblem(b.minLength, b.maxLength, b.pattern, b.format, o.minLength, o.maxLength, o.pattern, o.format);
        if (s != null) return s;
        if (b.minimum != null || b.exclusiveMinimum != null) {
            boolean ok = false;
            double bv = b.minimum != null ? b.minimum : b.exclusiveMinimum;
            boolean bEx = b.minimum == null;
            if (o.minimum != null) ok = o.minimum > bv || (o.minimum == bv && !bEx);
            if (o.exclusiveMinimum != null) ok = o.exclusiveMinimum >= bv;
            if (!ok) return "the lower bound is looser than the inherited one";
        }
        if (b.maximum != null || b.exclusiveMaximum != null) {
            boolean ok = false;
            double bv = b.maximum != null ? b.maximum : b.exclusiveMaximum;
            boolean bEx = b.maximum == null;
            if (o.maximum != null) ok = o.maximum < bv || (o.maximum == bv && !bEx);
            if (o.exclusiveMaximum != null) ok = o.exclusiveMaximum <= bv;
            if (!ok) return "the upper bound is looser than the inherited one";
        }
        if (b.multipleOf != null) {
            if (o.multipleOf == null) return "'multipleOf' cannot be removed";
            double q = o.multipleOf / b.multipleOf;
            if (Math.abs(q - Math.rint(q)) > 1e-9) {
                return "'multipleOf' " + o.multipleOf + " is not a multiple of the inherited " + b.multipleOf;
            }
        }
        if (b.enumValues != null) {
            if (o.enumValues == null) return "'enum' cannot be removed";
            for (Object v : o.enumValues) {
                boolean found = false;
                for (Object w : b.enumValues) {
                    if (v.equals(w) || (v instanceof Number && w instanceof Number
                            && ((Number) v).doubleValue() == ((Number) w).doubleValue())) {
                        found = true;
                        break;
                    }
                }
                if (!found) return "'enum' value " + v + " is not in the inherited 'enum'";
            }
        }
        return null;
    }

    private static String stringProblem(Integer bMin, Integer bMax, String bPattern, String bFormat,
            Integer oMin, Integer oMax, String oPattern, String oFormat) {
        if (bMin != null && (oMin == null || oMin < bMin)) return "'minLength' must be at least the inherited " + bMin;
        if (bMax != null && (oMax == null || oMax > bMax)) return "'maxLength' must be at most the inherited " + bMax;
        if (bPattern != null && !bPattern.equals(oPattern)) return "'pattern' must be the inherited pattern";
        if (bFormat != null && !bFormat.equals(oFormat)) return "'format' must be the inherited format";
        return null;
    }

    /** Checks every {@code assumedType} declared in {@code file} (§6.2.1). */
    private void checkAssumedTypes(SchemaFile file, Set<TypeDef> supertypes) {
        for (TypeDef typedef : file.types.values()) {
            for (Map.Entry<String, PropertyDef> entry : typedef.ownProperties.entrySet()) {
                PropertyDef prop = entry.getValue();
                if (prop instanceof ArrayProperty) prop = ((ArrayProperty) prop).items;
                if (!(prop instanceof TypeRefProperty)) continue;
                TypeRefProperty trp = (TypeRefProperty) prop;
                TypeDef assumed = trp.resolvedAssumedType;
                if (assumed == null) continue;
                String prefix = file.source + ": type '" + typedef.name + "', property '" + entry.getKey() + "': ";
                if (!supertypes.contains(trp.resolvedType)) {
                    throw new SchemaError(prefix + "'assumedType' is not allowed because type '"
                            + trp.typeName + "' has no subtypes");
                }
                if (assumed.abstractType) {
                    throw new SchemaError(prefix + "'assumedType' must be a concrete type, '"
                            + trp.assumedTypeName + "' is abstract");
                }
                if (!assumed.isSubtypeOf(trp.resolvedType)) {
                    throw new SchemaError(prefix + "'assumedType' '" + trp.assumedTypeName
                            + "' is not '" + trp.typeName + "' or one of its subtypes");
                }
            }
        }
    }

    // ------------------------------------------------------------------
    // Type parsing
    // ------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private TypeDef parseType(String name, Map<String, Object> data, org.oojs.model.Schema schema, String source) {
        Object extendsObj = data.get("extends");
        if (extendsObj != null && !(extendsObj instanceof String)) {
            throw new SchemaError(source + ": type '" + name + "' 'extends' must be a string");
        }
        String extendsName = (String) extendsObj;

        Object abstractObj = data.getOrDefault("abstract", Boolean.FALSE);
        if (!(abstractObj instanceof Boolean)) {
            throw new SchemaError(source + ": type '" + name + "' 'abstract' must be a boolean");
        }
        boolean abstractType = (Boolean) abstractObj;

        Object dvObj = data.get("discriminatorValue");
        if (dvObj != null && !(dvObj instanceof String)) {
            throw new SchemaError(source + ": type '" + name + "' 'discriminatorValue' must be a string");
        }
        String dv = (String) dvObj;

        // properties
        Map<String, PropertyDef> ownProps = new LinkedHashMap<>();
        Set<String> ownRedefines = new LinkedHashSet<>();
        Object propsObj = data.getOrDefault("properties", Collections.emptyMap());
        if (!(propsObj instanceof Map)) {
            throw new SchemaError(source + ": type '" + name + "' 'properties' must be an object");
        }
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) propsObj).entrySet()) {
            String propName = String.valueOf(entry.getKey());
            if (!PROP_NAME_RE.matcher(propName).matches()) {
                throw new SchemaError(source + ": property '" + propName + "' in type '" + name + "' violates naming rules");
            }
            if (!(entry.getValue() instanceof Map)) {
                throw new SchemaError(source + ": property '" + propName + "' in type '" + name + "' must be a JSON object");
            }
            Map<String, Object> propData = (Map<String, Object>) entry.getValue();
            Object redefinesObj = propData.get("redefines");
            if (redefinesObj != null && !(redefinesObj instanceof Boolean)) {
                throw new SchemaError(source + ": property '" + propName + "' in type '" + name
                        + "' 'redefines' must be a boolean");
            }
            if (Boolean.TRUE.equals(redefinesObj)) ownRedefines.add(propName);
            ownProps.put(propName, parseProperty(propName, propData, name, source));
        }

        // required
        List<String> ownRequired = new ArrayList<>();
        Object reqObj = data.getOrDefault("required", Collections.emptyList());
        if (!(reqObj instanceof List)) {
            throw new SchemaError(source + ": type '" + name + "' 'required' must be an array");
        }
        for (Object req : (List<?>) reqObj) {
            if (!(req instanceof String)) {
                throw new SchemaError(source + ": type '" + name + "' 'required' entries must be strings");
            }
            String reqStr = (String) req;
            if (ownRequired.contains(reqStr)) {
                throw new SchemaError(source + ": type '" + name + "' 'required' lists '" + reqStr + "' more than once");
            }
            ownRequired.add(reqStr);
        }

        TypeDef typedef = new TypeDef(name, schema.schemaId, abstractType, extendsName, dv,
                data.getOrDefault("title", "").toString(),
                data.getOrDefault("description", "").toString());
        typedef.ownProperties = ownProps;
        typedef.ownRedefines = ownRedefines;
        typedef.ownRequired = ownRequired;
        return typedef;
    }

    @SuppressWarnings("unchecked")
    private PropertyDef parseProperty(String propName, Map<String, Object> data, String typeName, String source) {
        boolean hasType    = data.containsKey("type");
        boolean hasRefType = data.containsKey("refType");

        if (hasType && hasRefType) {
            throw new SchemaError(source + ": property '" + propName + "' in type '" + typeName
                    + "' must not have both 'type' and 'refType'");
        }
        if (!hasType && !hasRefType) {
            throw new SchemaError(source + ": property '" + propName + "' in type '" + typeName
                    + "' missing 'type' or 'refType'");
        }

        if (data.containsKey("assumedType")) {
            Object declared = data.get("type");
            if (hasRefType || "array".equals(declared) || PRIMITIVE_TYPES.contains(declared)) {
                throw new SchemaError(source + ": property '" + propName + "' in type '" + typeName
                        + "': 'assumedType' is only allowed on a type reference");
            }
            Object assumed = data.get("assumedType");
            if (!(assumed instanceof String)) {
                throw new SchemaError(source + ": property '" + propName + "' in type '" + typeName
                        + "': 'assumedType' must be a string");
            }
        }

        if (hasRefType) return parseIdRefProperty(propName, data, typeName, source);

        Object kindObj = data.get("type");
        if (!(kindObj instanceof String)) {
            throw new SchemaError(source + ": property '" + propName + "' in type '" + typeName + "' 'type' must be a string");
        }
        String kind = (String) kindObj;

        if ("array".equals(kind)) return parseArrayProperty(propName, data, typeName, source);
        if (PRIMITIVE_TYPES.contains(kind)) return parsePrimitiveProperty(propName, data, typeName, source);
        return new TypeRefProperty(kind, (String) data.get("assumedType"),
                data.getOrDefault("title", "").toString(),
                data.getOrDefault("description", "").toString());
    }

    private IdRefProperty parseIdRefProperty(String propName, Map<String, Object> data,
            String typeName, String source) {
        Object rtObj = data.get("refType");
        if (!(rtObj instanceof String) || ((String) rtObj).trim().isEmpty()) {
            throw new SchemaError(source + ": property '" + propName + "' in type '" + typeName
                    + "' 'refType' must be a non-empty string");
        }
        IdRefProperty prop = new IdRefProperty((String) rtObj);
        prop.title       = data.getOrDefault("title", "").toString();
        prop.description = data.getOrDefault("description", "").toString();
        prop.minLength   = readNonNegInt(data, "minLength", propName, typeName, source);
        prop.maxLength   = readNonNegInt(data, "maxLength", propName, typeName, source);
        if (prop.minLength != null && prop.maxLength != null && prop.minLength > prop.maxLength) {
            throw new SchemaError(source + ": 'minLength' > 'maxLength' on '" + propName + "' in '" + typeName + "'");
        }
        Object patObj = data.get("pattern");
        if (patObj != null) {
            if (!(patObj instanceof String))
                throw new SchemaError(source + ": 'pattern' on '" + propName + "' must be a string");
            prop.pattern = (String) patObj;
        }
        return prop;
    }

    private PrimitiveProperty parsePrimitiveProperty(String propName, Map<String, Object> data,
            String typeName, String source) {
        String kind = (String) data.get("type");

        Integer minLength = null, maxLength = null;
        String pattern = null, format = null;
        Double minimum = null, maximum = null, exclusiveMinimum = null, exclusiveMaximum = null, multipleOf = null;
        List<Object> enumValues = null;

        if ("string".equals(kind)) {
            minLength = readNonNegInt(data, "minLength", propName, typeName, source);
            maxLength = readNonNegInt(data, "maxLength", propName, typeName, source);
            if (minLength != null && maxLength != null && minLength > maxLength) {
                throw new SchemaError(source + ": 'minLength' > 'maxLength' on '" + propName + "' in '" + typeName + "'");
            }
            Object patObj = data.get("pattern");
            if (patObj != null) {
                if (!(patObj instanceof String)) throw new SchemaError(source + ": 'pattern' on '" + propName + "' must be a string");
                pattern = (String) patObj;
            }
            Object fmtObj = data.get("format");
            if (fmtObj instanceof String) format = (String) fmtObj;
            enumValues = readEnum(data, propName, source);
        } else if ("integer".equals(kind) || "number".equals(kind)) {
            minimum = readNumber(data, "minimum", propName, typeName, source);
            maximum = readNumber(data, "maximum", propName, typeName, source);
            exclusiveMinimum = readNumber(data, "exclusiveMinimum", propName, typeName, source);
            exclusiveMaximum = readNumber(data, "exclusiveMaximum", propName, typeName, source);
            if (minimum != null && exclusiveMinimum != null) {
                throw new SchemaError(source + ": 'minimum' and 'exclusiveMinimum' are mutually exclusive on '"
                        + propName + "' in '" + typeName + "'");
            }
            if (maximum != null && exclusiveMaximum != null) {
                throw new SchemaError(source + ": 'maximum' and 'exclusiveMaximum' are mutually exclusive on '"
                        + propName + "' in '" + typeName + "'");
            }
            Object moObj = data.get("multipleOf");
            if (moObj != null) {
                if (moObj instanceof Boolean || !(moObj instanceof Number) || ((Number) moObj).doubleValue() <= 0) {
                    throw new SchemaError(source + ": 'multipleOf' on '" + propName + "' must be > 0");
                }
                multipleOf = ((Number) moObj).doubleValue();
            }
            enumValues = readEnum(data, propName, source);
        }

        return new PrimitiveProperty(kind,
                data.getOrDefault("title", "").toString(),
                data.getOrDefault("description", "").toString(),
                minLength, maxLength, pattern, format,
                minimum, maximum, exclusiveMinimum, exclusiveMaximum, multipleOf, enumValues);
    }

    private ArrayProperty parseArrayProperty(String propName, Map<String, Object> data,
            String typeName, String source) {
        if (!data.containsKey("items")) {
            throw new SchemaError(source + ": array property '" + propName + "' in '" + typeName + "' missing 'items'");
        }
        Object itemsObj = data.get("items");
        if (!(itemsObj instanceof Map)) {
            throw new SchemaError(source + ": array property '" + propName + "' in '" + typeName + "' 'items' must be an object");
        }
        if (((Map<?, ?>) itemsObj).containsKey("redefines")) {
            throw new SchemaError(source + ": 'redefines' is not allowed on the 'items' of '" + propName
                    + "' in '" + typeName + "'; declare it on the array property");
        }
        @SuppressWarnings("unchecked")
        PropertyDef items = parseProperty(propName + ".items", (Map<String, Object>) itemsObj, typeName, source);
        if (items instanceof ArrayProperty) {
            throw new SchemaError(source + ": nested arrays are not supported in v1.0 (property '" + propName + "' in '" + typeName + "')");
        }

        Integer minItems = readNonNegInt(data, "minItems", propName, typeName, source);
        int minItemsVal = minItems != null ? minItems : 0;
        Integer maxItems = readNonNegInt(data, "maxItems", propName, typeName, source);
        if (maxItems != null && minItemsVal > maxItems) {
            throw new SchemaError(source + ": 'minItems' > 'maxItems' on '" + propName + "' in '" + typeName + "'");
        }

        Object uniqueObj = data.getOrDefault("uniqueItems", Boolean.FALSE);
        if (!(uniqueObj instanceof Boolean)) {
            throw new SchemaError(source + ": 'uniqueItems' on '" + propName + "' must be a boolean");
        }

        return new ArrayProperty(items, minItemsVal, maxItems, (Boolean) uniqueObj,
                data.getOrDefault("title", "").toString(),
                data.getOrDefault("description", "").toString());
    }

    // ------------------------------------------------------------------
    // Hierarchy resolution
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // Property type-reference resolution (pass 3)
    // ------------------------------------------------------------------

    private void resolvePropertyTypeRefs(SchemaFile file, Map<String, SchemaFile> byPackage) {
        for (Map.Entry<String, TypeDef> typeEntry : file.types.entrySet()) {
            String typeName = typeEntry.getKey();
            for (Map.Entry<String, PropertyDef> propEntry : typeEntry.getValue().ownProperties.entrySet()) {
                resolvePropertyTypeRef(propEntry.getValue(), file, byPackage,
                        "type '" + typeName + "', property '" + propEntry.getKey() + "'");
            }
        }
    }

    private void resolvePropertyTypeRef(PropertyDef prop, SchemaFile file,
            Map<String, SchemaFile> byPackage, String context) {
        if (prop instanceof TypeRefProperty) {
            TypeRefProperty trp = (TypeRefProperty) prop;
            trp.resolvedType = resolveTypeRef(trp.typeName, file, byPackage, context);
            if (trp.assumedTypeName != null) {
                trp.resolvedAssumedType = resolveTypeRef(trp.assumedTypeName, file, byPackage,
                        context + ", 'assumedType'");
            }
        } else if (prop instanceof IdRefProperty) {
            IdRefProperty irp = (IdRefProperty) prop;
            irp.resolvedType = resolveTypeRef(irp.typeName, file, byPackage, context);
        } else if (prop instanceof ArrayProperty) {
            resolvePropertyTypeRef(((ArrayProperty) prop).items, file, byPackage, context + ".items");
        }
        // PrimitiveProperty has no type references to resolve
    }

    private void resolveHierarchy(List<SchemaFile> files, Map<String, SchemaFile> byPackage) {
        for (SchemaFile file : files) {
            for (Map.Entry<String, TypeDef> entry : file.types.entrySet()) {
                TypeDef typedef = entry.getValue();
                if (typedef.extendsName != null) {
                    typedef.supertype = resolveTypeRef(typedef.extendsName, file, byPackage,
                            "type '" + entry.getKey() + "'");
                }
            }
        }

        // Cycle detection, across packages
        for (SchemaFile file : files) {
            for (TypeDef typedef : file.types.values()) {
                Set<TypeDef> visited = Collections.newSetFromMap(new IdentityHashMap<>());
                for (TypeDef current = typedef; current != null; current = current.supertype) {
                    if (!visited.add(current)) {
                        throw new SchemaError(file.source + ": inheritance cycle detected involving type '"
                                + typedef.name + "'");
                    }
                }
            }
        }
    }

    /** Resolves a type reference written in {@code file}: a name of its package, or {@code package.Name}. */
    private TypeDef resolveTypeRef(String ref, SchemaFile file, Map<String, SchemaFile> byPackage, String context) {
        String prefix = file.source + ": " + context + ": ";
        if (ref.contains(".")) {
            String[] parts = ref.split("\\.", 2);
            String pkg = parts[0], name = parts[1];
            if (!pkg.equals(file.packageName) && !file.imports.contains(pkg)) {
                throw new SchemaError(prefix + "'" + ref + "' references package '" + pkg
                        + "', which is not in 'imports'");
            }
            TypeDef typedef = byPackage.get(pkg).types.get(name);
            if (typedef == null) {
                throw new SchemaError(prefix + "type '" + name + "' not found in package '" + pkg + "'");
            }
            return typedef;
        }

        TypeDef typedef = file.types.get(ref);
        if (typedef == null) {
            throw new SchemaError(prefix + "type '" + ref + "' not found in "
                    + (file.packageName != null ? "package '" + file.packageName + "'" : "the schema"));
        }
        return typedef;
    }

    // ------------------------------------------------------------------
    // Public lookup API
    // ------------------------------------------------------------------

    /** The loaded schema with the given {@code $id}, or null if there is none. */
    public org.oojs.model.Schema getSchema(String schemaId) {
        return schemas.get(schemaId);
    }

    /**
     * Unloads the schema with the given {@code $id} (Appendix B.5): the schema is removed
     * with all its packages and types, and so is everything the registry derived from it.
     * Other loaded schemas are not affected, since schemas do not depend on each other.
     * The same {@code $id} can be loaded again afterwards.
     *
     * <p>A validation that already started completes against the schema it was given.
     * After this method returns, {@link #getSchema} and {@link #findSchema} no longer
     * return the schema, so a validation that resolves it later does not find it.
     *
     * @return true if the schema was loaded and is now removed, false if no schema
     *         with that {@code $id} is loaded (nothing changes)
     */
    public synchronized boolean unload(String schemaId) {
        if (schemaId == null || schemas.remove(schemaId) == null) return false;
        scopes.remove(schemaId);
        return true;
    }
    /**
     * Returns the loaded schema with the given title and {@code $version}, or null if
     * there is none. The pair is not guaranteed to be unique (§4.7): if several loaded
     * schemas share it, the caller must select the schema by {@code $id}.
     */
    public org.oojs.model.Schema findSchema(String title, String version) {
        List<org.oojs.model.Schema> found = new ArrayList<>();
        for (org.oojs.model.Schema schema : schemas.values()) {
            if (schema.title.equals(title) && schema.version.equals(version)) found.add(schema);
        }
        if (found.size() > 1) {
            found.sort(Comparator.comparing(schema -> schema.schemaId));
            throw new SchemaError("ambiguous schema: '" + title + "' " + version + " matches both '"
                    + found.get(0).schemaId + "' and '" + found.get(1).schemaId + "'; select it by $id");
        }
        return found.isEmpty() ? null : found.get(0);
    }

    /**
     * The type of {@code schema} with the given discriminator value, or null if
     * there is none.
     */
    public TypeDef lookupByDiscriminatorValue(String dv, org.oojs.model.Schema schema) {
        return scopeOf(schema).lookup(dv);
    }

    /**
     * True if {@code type} is the supertype of some type of {@code schema},
     * in any of its packages (§7.2). Used to decide whether an embedded object may omit
     * the discriminator.
     */
    public boolean hasSubtypes(TypeDef type, org.oojs.model.Schema schema) {
        return scopeOf(schema).hasSubtypes(type);
    }

    Scope scopeOf(org.oojs.model.Schema schema) {
        // Every loaded schema has its scope. A schema that was unloaded while a caller still
        // holds it (or replaced by a reload of the same $id) gets a scope that is not kept,
        // so it does not come back into the registry.
        Scope scope = scopes.get(schema.schemaId);
        return scope != null && schemas.get(schema.schemaId) == schema ? scope : Scope.of(schema);
    }

    /**
     * The type of {@code schema} with the given name, or null. The name can be qualified
     * with its package ({@code billing.Invoice}), which is required if several packages
     * declare the same name.
     */
    public TypeDef resolveType(String name, org.oojs.model.Schema schema) {
        TypeDef typedef = schema.types.get(name);
        if (typedef != null || !name.contains(".")) return typedef;
        for (TypeDef candidate : schema.types.values()) {
            if (name.equals(candidate.packageName + "." + candidate.name)) return candidate;
        }
        return null;
    }

    public TypeDef resolveTypeIn(String name, String schemaId) {
        org.oojs.model.Schema schema = schemas.get(schemaId);
        return schema == null ? null : resolveType(name, schema);
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private Integer readNonNegInt(Map<String, Object> data, String key, String propName, String typeName, String source) {
        Object v = data.get(key);
        if (v == null) return null;
        if (!(v instanceof Integer) || (Integer) v < 0) {
            throw new SchemaError(source + ": '" + key + "' on property '" + propName
                    + "' in '" + typeName + "' must be a non-negative integer");
        }
        return (Integer) v;
    }

    private Double readNumber(Map<String, Object> data, String key, String propName, String typeName, String source) {
        Object v = data.get(key);
        if (v == null) return null;
        if (v instanceof Boolean || !(v instanceof Number)) {
            throw new SchemaError(source + ": '" + key + "' on property '" + propName
                    + "' in '" + typeName + "' must be a number");
        }
        return ((Number) v).doubleValue();
    }

    @SuppressWarnings("unchecked")
    private List<Object> readEnum(Map<String, Object> data, String propName, String source) {
        Object rawEnum = data.get("enum");
        if (rawEnum == null) return null;
        if (!(rawEnum instanceof List) || ((List<?>) rawEnum).isEmpty()) {
            throw new SchemaError(source + ": 'enum' on '" + propName + "' must be a non-empty array");
        }
        return new ArrayList<>((List<Object>) rawEnum);
    }
}
