# OOJS — Java Implementation

Java 11+ port of the [Object-Oriented JSON Schema](../README.md) reference implementation.
The only runtime dependency is Jackson for JSON parsing.

## Requirements

- JDK 11+ to use the library
- JDK 17+ to build it (Gradle wrapper included)

## Dependency

The library is published on Maven Central as `com.cabolabs:json-object-schema`, starting with version `0.9.0` (not released yet).

```groovy
implementation 'com.cabolabs:json-object-schema:0.9.0'
```

```xml
<dependency>
    <groupId>com.cabolabs</groupId>
    <artifactId>json-object-schema</artifactId>
    <version>0.9.0</version>
</dependency>
```

The Java packages are `org.oojs`.

## Quick Start

```java
import org.oojs.Registry;
import org.oojs.Validator;
import org.oojs.model.Schema;

Registry registry = new Registry();
Schema schema = registry.loadFile("examples/clinical.oojs.json");

Map<String, Object> instance = Map.of(
    "$schema",   "https://example.org/schemas/clinical",   // schema and version the
    "$version",  "1.0.0",                                 // document conforms to (spec §8.14)
    "_type",     "Observation",
    "id",        "obs-001",
    "timestamp", "2026-03-29T10:00:00Z",
    "subjectId", "patient-42",
    "code",      "8480-6",
    "value",     120
);

var errors = new Validator(registry).validate(instance, schema.types.get("Observation"), schema);

if (errors.isEmpty()) {
    System.out.println("valid");
} else {
    errors.forEach(System.out::println);  // /path: [ERROR_CODE] human message
}
```

## API

### `Registry`

Holds loaded schemas and provides O(1) lookup by discriminator value.

Schemas in a registry are isolated: a schema cannot reference another one, and a validation against a schema only sees the types of that schema, from all its packages (spec §10.5). Lookups therefore take the schema to search.

```java
Registry registry = new Registry();

// Load from file, JSON string, or Map
Schema schema = registry.loadFile("/path/to/my.oojs.json");
Schema schema = registry.loadJson("{\"$oojs\":\"1.0\", ...}");
Schema schema = registry.loadMap(Map.of("$oojs", "1.0", ...));

// A schema split into packages: load any of its files, the others are read from its `packages`
Schema schema = registry.loadFile("/path/to/core.oojs.json");
// ...or pass all its files already parsed, in any order
Schema schema = registry.loadMaps(List.of(coreMap, billingMap));

// Lookup
Schema  schema  = registry.getSchema("https://example.org/schemas/my");
TypeDef typedef = registry.lookupByDiscriminatorValue("Observation", schema);
Schema  byName  = registry.findSchema("Clinical", "1.0.0");  // title + $version; throws if ambiguous
TypeDef typedef = registry.resolveType("Observation", schema);
TypeDef typedef = registry.resolveTypeIn("Observation", schemaId);

// Unload a schema, with all its packages (Appendix B.5)
boolean wasLoaded = registry.unload("https://example.org/schemas/my");  // false if it was not loaded
```

Multiple schemas, and multiple versions of a schema, can be loaded into one registry. `unload` removes one of them without touching the others; a validation already running completes against the schema it was given, and validations that start later do not find it. `schema.types` holds the types of all the packages of a schema, keyed by type name (or `package.TypeName` for a name declared in more than one package).

### `Validator`

```java
// Default: collect all errors
Validator validator = new Validator(registry);

// Fail-fast: stop after the first error
Validator validator = new Validator(registry, true);

// Validate a decoded Map
List<ValidationError> errors = validator.validate(instance, typedef, schema);

// Validate a JSON string
List<ValidationError> errors = validator.validateJson("{\"_type\":\"Observation\",...}", "Observation", schema);
```

### Error model

Each `ValidationError` carries:

| Field | Type | Description |
|-------|------|-------------|
| `path` | `String` | RFC 6901 JSON Pointer to the failing location. The instance root is `""` (printed as `(root)` by `toString()`); for graph documents the pointer is relative to the graph document root, e.g. `/objects/emp-alice/department` |
| `code` | `String` | One of the `ErrorCode` constants (see below) |
| `message` | `String` | Human-readable description |
| `params` | `Map<String, Object>` | Code-specific details; for `MISSING_REQUIRED`, `missingProperty` holds the absent property's name. Empty for other codes, never `null` |

```java
for (ValidationError e : errors) {
    System.out.println(e);          // "/findings/0: [MISSING_REQUIRED] missing required property 'id'"
    System.out.println(e.path);     // "/findings/0"
    System.out.println(e.code);     // "MISSING_REQUIRED"
    System.out.println(e.message);  // "missing required property 'id'"
    System.out.println(e.params);   // {missingProperty=id}
}
```

#### Error codes (`ErrorCode`)

| Constant | Trigger |
|----------|---------|
| `MISSING_DISCRIMINATOR` | Discriminator property absent where required: the document root, top-level graph objects, and embedded objects whose declared type is abstract or has subtypes (spec §7.2) |
| `INVALID_DISCRIMINATOR_TYPE` | Discriminator value is not a string |
| `UNKNOWN_TYPE` | Discriminator value maps to no loaded type |
| `ABSTRACT_TYPE` | Discriminator names an abstract type |
| `TYPE_MISMATCH` | Concrete type is not a subtype of the expected type |
| `MISSING_REQUIRED` | A required property is absent |
| `ADDITIONAL_PROPERTY` | An undeclared property is present in closed-world mode |
| `STRING_TOO_SHORT` | String length < `minLength` |
| `STRING_TOO_LONG` | String length > `maxLength` |
| `PATTERN_MISMATCH` | String does not match `pattern` |
| `ENUM_MISMATCH` | Value not in `enum` list |
| `BELOW_MINIMUM` | Number < `minimum` |
| `ABOVE_MAXIMUM` | Number > `maximum` |
| `BELOW_EXCLUSIVE_MINIMUM` | Number ≤ `exclusiveMinimum` |
| `ABOVE_EXCLUSIVE_MAXIMUM` | Number ≥ `exclusiveMaximum` |
| `NOT_MULTIPLE_OF` | Number is not a multiple of `multipleOf` |
| `NOT_INTEGER` | Float value has a non-zero fractional part for an `integer` field |
| `ARRAY_TOO_SHORT` | Array length < `minItems` |
| `ARRAY_TOO_LONG` | Array length > `maxItems` |
| `ARRAY_DUPLICATE_ITEMS` | Non-unique items with `uniqueItems: true` |
| `UNRESOLVED_REFERENCE` | A graph-document `$ref-id` matches the id of no object in `objects` |
| `MISSING_SCHEMA` | The document root has no `$schema` declaration (spec §8.14) |
| `SCHEMA_MISMATCH` | The document's `$schema` is not the `$id` of the schema validated against |
| `MISSING_VERSION` | The document root has no `$version` declaration (spec §8.14) |
| `VERSION_MISMATCH` | The document's `$version` is not the schema's `$version` (or is malformed) |

A document with a `MISSING_*` or `*_MISMATCH` declaration error is not validated further. In a graph document the declaration is on the graph root, once for all its objects.

### `SchemaError`

Thrown by `Registry` methods when a schema document is structurally invalid, including a missing or malformed `$version` (strict `MAJOR.MINOR.PATCH`, spec §4.7), or an already-loaded `$id` with a different `$version` (each version has its own `$id`).

```java
try {
    registry.loadFile("bad.oojs.json");
} catch (SchemaError e) {
    System.err.println(e.getMessage());
}
```

## Schema Format (brief reference)

```json
{
  "$oojs": "1.0",
  "$id": "https://example.org/schemas/my/1.0.0",
  "$version": "1.0.0",
  "title": "Optional title (the schema's human-readable name)",
  "discriminator": "_type",
  "additionalProperties": false,
  "types": {
    "MyBase": {
      "abstract": true,
      "properties": {
        "id":    { "type": "string", "minLength": 1 },
        "score": { "type": "number", "minimum": 0, "maximum": 100 }
      },
      "required": ["id"]
    },
    "MyConcrete": {
      "extends": "MyBase",
      "discriminatorValue": "concrete",
      "properties": {
        "tags":   { "type": "array", "items": { "type": "string" }, "uniqueItems": true },
        "status": { "type": "string", "enum": ["active", "inactive"] },
        "ref":    { "type": "SomeType" }
      },
      "required": ["status"]
    }
  }
}
```

A subtype replaces an inherited property only with `"redefines": true` and a narrower definition ([§6.5](../spec/oojs-spec.md#sec-6-5)). A type reference can declare `assumedType`, the type of a value without discriminator ([§6.2.1](../spec/oojs-spec.md#sec-6-2-1)). Id references are written `{ "refType": "SomeType" }` ([§6.4](../spec/oojs-spec.md#sec-6-4)). A schema can be split into packages ([§4.4](../spec/oojs-spec.md#sec-4-4)).

### Naming rules

| Element | Pattern | Examples |
|---------|---------|---------|
| Type names | `^[A-Z][A-Za-z0-9_]*$` | `Observation`, `ClinicalEntry` |
| Property names | `^[a-z_][A-Za-z0-9_]*$` | `subject_id`, `icdCode` |
| Package names | same as property names | `core`, `data_types` |

### Primitive property constraints

| Constraint | Applies to | Description |
|-----------|-----------|-------------|
| `minLength` / `maxLength` | `string` | Unicode code-point count via `String.codePointCount` |
| `pattern` | `string` | ECMA regex matched with `Pattern.compile` (search semantics, anchors not implicit) |
| `format` | `string` | Informational only — not enforced in v1.0 |
| `enum` | `string`, `integer`, `number` | Allowed values list |
| `minimum` / `maximum` | `integer`, `number` | Inclusive bounds |
| `exclusiveMinimum` / `exclusiveMaximum` | `integer`, `number` | Exclusive bounds (mutually exclusive with inclusive counterparts) |
| `multipleOf` | `integer`, `number` | Must be > 0; floating-point safe via `Math.round(remainder * 1e10) / 1e10` |
| `minItems` / `maxItems` | `array` | Length bounds |
| `uniqueItems` | `array` | JSON-serialization equality with recursively sorted keys |

## Project Structure

```
java/
├── build.gradle           Gradle build (JDK 11+, Jackson, JUnit 5)
├── settings.gradle
├── src/main/java/org/oojs/
│   ├── model/
│   │   ├── PropertyDef.java        Marker interface for property types
│   │   ├── PrimitiveProperty.java  string/integer/number/boolean/null + constraints
│   │   ├── TypeRefProperty.java    Reference to another named type
│   │   ├── ArrayProperty.java      Array with homogeneous item type
│   │   ├── TypeDef.java            Type definition with inheritance helpers
│   │   └── Schema.java             Schema (types of all its packages)
│   ├── SchemaError.java            Thrown on structural schema errors
│   ├── Registry.java               Two-pass loader + discriminator index
│   ├── ErrorCode.java              All 20 error code constants
│   ├── ValidationError.java        path + code + message
│   └── Validator.java              4-phase validator
└── src/test/java/org/oojs/
    ├── TestHelpers.java              Shared fixtures and assertion helpers
    ├── SchemaLoadingTest.java        §4–6, §10–11: schema parsing rules
    ├── DiscriminatorTest.java        §7, §9.2 phase 1: discriminator resolution
    ├── RequiredTest.java             §5.6, §9.2 phase 2: required properties
    ├── AdditionalPropertiesTest.java §8.4, §9.2 phase 3: closed-world
    ├── StringConstraintsTest.java    §6.1, §9.3: string constraints
    ├── NumericConstraintsTest.java   §6.1, §9.3: numeric constraints
    ├── ArrayConstraintsTest.java     §6.3, §9.2 phase 4: array constraints
    ├── PolymorphicArrayTest.java     §7–8: polymorphic array dispatch
    ├── FailFastTest.java             §9.6: fail-fast mode
    ├── ClinicalExampleTest.java      Integration: reuses examples/ fixtures
    ├── SubtypeCheckTest.java         §9.4: isSubtypeOf
    ├── EffectivePropertySetTest.java §9.5: effectiveProperties / effectiveRequired
    └── CoverageCompletionTest.java   Edge cases and coverage completion
```

## Running the Tests

```bash
cd java/
./gradlew test
```

Expected output:

```
BUILD SUCCESSFUL
> Task :test
88 tests completed, 0 failed
```

The integration tests (`ClinicalExampleTest`) read directly from `../examples/` so no fixture duplication is needed.

## Publishing

Releases go to Maven Central through the [Central Portal](https://central.sonatype.com). A published version cannot be changed or removed.

Once per maintainer:

1. Verify the `com.cabolabs` namespace in the Portal (DNS TXT record on `cabolabs.com`).
2. Generate a user token in the Portal.
3. Publish the public GPG key: `gpg --keyserver keyserver.ubuntu.com --send-keys <KEYID>`.
4. Add to `~/.gradle/gradle.properties` (never to this repository):

```properties
mavenCentralUsername=<token username>
mavenCentralPassword=<token password>
signing.keyId=<last 8 characters of the key id>
signing.password=<key passphrase>
signing.secretKeyRingFile=/home/<user>/.gnupg/secring.gpg
```

The key ring file is created with `gpg --export-secret-keys <KEYID> > ~/.gnupg/secring.gpg`. It holds the private key: keep it readable only by you.

Each release, from `master`:

```bash
cd java/
./gradlew test
./gradlew publishToMavenLocal      # check the jars and the POM under ~/.m2
./gradlew publishToMavenCentral    # uploads; does not release
```

Then check the deployment at <https://central.sonatype.com/publishing/deployments>, publish it there, and tag `java-v<version>`.

## Java-specific Notes

- **JSON decoding:** Jackson deserialises JSON objects as `Map<String, Object>`, arrays as `List<Object>`, and numbers as `Integer`, `Long`, or `Double` depending on magnitude and presence of a decimal point. The validator handles all three numeric types uniformly via `Number.doubleValue()`.
- **String lengths:** `String.codePointCount(0, s.length())` is used so that supplementary Unicode characters count as one code point, matching the behaviour of the other implementations.
- **Regex patterns:** `Pattern.compile(pattern).matcher(value).find()` uses search semantics (anchors are not implicit), like ECMA-262. The syntax and some behaviors are those of `java.util.regex`, not ECMA-262; see [Known Limitations](#known-limitations). Invalid patterns yield `PATTERN_MISMATCH` rather than a runtime exception.
- **`multipleOf` precision:** `Math.round(remainder * 1e10) / 1e10` mirrors the Python `round(num % m, 10)` approach to avoid floating-point false positives.
- **`uniqueItems` and `enum`:** values are equal as defined in [§6.6](../spec/oojs-spec.md#sec-6-6). Numbers are compared by mathematical value as `BigDecimal`, never as `float` or `double`: `1`, `1.0` and `1e0` are the same value, and `9007199254740993` and `9007199254740992` are different. Objects are equal whatever the order of their keys, arrays are equal in order, and a string, a boolean, a number and `null` are never equal to each other. See [Numbers](#numbers-what-the-validator-can-see) for what the validator can see of a number.

## Known Limitations

Where this implementation differs from the specification, or does not check what the specification asks. Found by testing the Java implementation; the other implementations were not checked. Each limitation has a test in [`KnownLimitationsTest`](src/test/java/org/oojs/KnownLimitationsTest.java) that asserts today's behavior, so the test fails when the limitation is fixed.

### Regular expressions are Java's, not ECMA-262's

The spec requires `pattern` to be an ECMA-262 regular expression ([§6.1.1](../spec/oojs-spec.md)). The implementation uses `java.util.regex`. Simple patterns behave the same (`^https?://`, `^[a-z]+-[0-9]+$`). These differences were observed:

| Pattern | Value | ECMA-262 | This implementation |
|---------|-------|----------|---------------------|
| `^abc$` | `"abc\n"` | no match (`$` only at the end) | matches (`$` also matches before a final line break) |
| `^a\sb$` | `"a\u00A0b"` (no-break space) | matches (`\s` includes Unicode spaces) | no match (`\s` is ASCII only) |
| `^[^]$` | `"x"` | matches (`[^]` is any character) | error: the pattern is invalid in Java |
| `^\p{L}+$` | `"abc"` | no match without the `u` flag (`\p` is a literal `p`) | matches (Unicode property class) |

A schema that uses such constructs can give different results here than in an ECMA-262 implementation, and than in JSON Schema validators that follow ECMA-262. Until the dialect is handled, keep patterns to the common subset (character classes, quantifiers, groups, alternation, `^` and `$`). Keep in mind that `$` here also accepts a final line break, so a value like `"abc\n"` passes `^abc$`.

### A pattern is not checked when the schema is loaded

The spec says the value of `pattern` MUST be a valid regular expression. The loader only checks that it is a string. A pattern that Java cannot compile loads without error, and is reported when a value is validated, as a `PATTERN_MISMATCH` error that says the pattern is invalid.

### Unknown keywords on a property are ignored

A property definition with a keyword OOJS does not define (`{ "type": "string", "bogus": 1 }`) loads, and the keyword has no effect. The meta-schema rejects it. Before `redefines` was supported, a misspelled or unsupported keyword was accepted silently in the same way. Validate schema files against `spec/oojs-1.0-meta-schema.json` to catch them.

### Numbers: what the validator can see

Equality of numbers (`uniqueItems`, `enum`) is by mathematical value and uses `BigDecimal` ([`JsonValues`](src/main/java/org/oojs/JsonValues.java)). What reaches that comparison is limited by how the number was read, and the validator accepts only some Java types as numbers:

- A document read with `validateJson` is parsed by Jackson into `Integer`, `Long` or `Double`. Integers up to the range of `long` are exact. A number with a fraction or exponent is rounded to a `double` by the parser, so two different values that round to the same `double` (for example `0.1` and `0.1000000000000000055511151231257827`) reach the validator as the same number and are reported as duplicates.
- An integer outside the range of `long` is read by Jackson as a `BigInteger`, and a `BigDecimal` or `BigInteger` in a document passed to `validate` is the same: the validator does not accept them as numbers and reports `TYPE_MISMATCH`.
- The numeric constraints `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum` and `multipleOf` are still compared as `double` (see [Integers beyond 2^53](#integers-beyond-2-53-lose-precision-in-range-checks)); only equality uses `BigDecimal`.

These limits are pinned by `limit_*` tests in [`ValueEqualityTest`](src/test/java/org/oojs/ValueEqualityTest.java). The specification asks a processor to state this kind of limit ([§6.6](../spec/oojs-spec.md#sec-6-6)).

### Integers beyond 2^53 lose precision in range checks

`minimum`, `maximum` and the exclusive bounds are compared as `double`. With `"maximum": 9007199254740992`, the value `9007199254740993` is accepted. This only matters for integers above 2^53.

### Performance

`uniqueItems` builds a canonical text of every item to compare them (issue #33).

### Referential integrity is not checked

`refType` properties are validated as strings only, as the spec says ([§6.4](../spec/oojs-spec.md)): the validator does not check that the reference exists or that it has the declared type.
