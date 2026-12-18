# OOJS conformance tests

Language-independent test cases for OOJS validators. An implementation follows the specification for a feature if it gives the expected result for every case of that feature.

## Layout

One directory per feature, containing JSON files:

| Directory | Feature | Spec |
|-----------|---------|------|
| `assumed-type/` | `assumedType` on type reference properties | §6.2.1 |
| `redefinition/` | `redefines`: narrowing an inherited property in a subtype | §6.5 |
| `inheritance/` | instances of subtypes: inherited properties and required, polymorphic values, abstract types, custom discriminators, open world | §7, §8 |
| `value-equality/` | equality of values in `uniqueItems` and `enum`: numbers by mathematical value, objects without key order, arrays in order | §6.6 |
| `meta-schema/` | property definitions the meta-schema must accept or reject (not validator tests: a different format, see below) | §6 |

## Format

Each file is an array of **groups**. A group has a `description` and a schema, given in one of two ways:

- `schema`: a schema made of a single file.
- `schemaFiles`: a schema made of several packages, as the array of its files.

A group is then one of:

- **A load error**: `"loadError": true`. Loading the schema MUST fail. The error message is not specified.
- **A list of tests**: `"tests": [...]`. The schema MUST load, and each test MUST give the expected errors.

Each test has a `description`, the expected `errors`, and one of:

- `type` and `instance`: validate `instance` as a standalone document whose root is validated against the type named `type`.
- `graph`: validate `graph` as a graph document.

`errors` is the complete list of errors expected in full (not fail-fast) validation mode, each with its `code` and `path`. An empty list means the document is valid. The order of the errors, their messages and their `params` are not compared.

```json
[
  {
    "description": "concrete declared type with subtypes",
    "schema": { "$oojs": "1.0", "$id": "...", "$version": "1.0.0", "types": { } },
    "tests": [
      {
        "description": "required properties of the assumed type apply",
        "type": "Node",
        "instance": { "$schema": "...", "$version": "1.0.0", "_type": "Node", "name": {} },
        "errors": [ { "code": "MISSING_REQUIRED", "path": "/name" } ]
      }
    ]
  }
]
```

## Running

A runner needs to do the following for each group:

1. Load the schema into a new, empty registry. If `loadError` is true, check that loading fails and go to the next group.
2. Validate the `instance` or `graph` of each test against the loaded schema.
3. Compare the set of reported `(code, path)` pairs with `errors`.

The Java runner is [`ConformanceTest.java`](../java/src/test/java/org/oojs/ConformanceTest.java):

```
cd java
./gradlew test --tests '*ConformanceTest'
```

## Numbers in the fixtures

The fixtures of `value-equality/` use different notations of the same number (`1.0`, `1e2`, `0.10`, `-0`), which any JSON parser reads correctly. Two cases (in `unique-items.json` and `enum.json`) use `9007199254740993` and `9007199254740992`, which are different values ([§6.6](../spec/oojs-spec.md#sec-6-6)) but the same 64-bit floating-point number. A runner whose parser turns every number into a 64-bit floating-point number cannot run these cases; it MUST say that it skips them, and not run them with rounded numbers.

## Testing a JSON Schema emitter

The `type`/`instance` tests can also check the JSON Schema produced by an emitter ([§13](../spec/oojs-spec.md#sec-13)): emit the schema of the group, validate the `instance` against the entry of `type` (with the root requirements of §13.2), and compare only validity with `errors`: empty means the emitted schema MUST accept the instance, non-empty means it MUST reject it. Error codes and paths are not compared. The `graph` tests have no JSON Schema equivalent and are skipped.

## Meta-schema fixtures

`meta-schema/property-definitions.json` is an array of `{ "description", "property", "valid" }`. To run a case, put `property` in a schema document as the property `p` of a type, and validate that document against `spec/oojs-1.0-meta-schema.json`: the meta-schema MUST accept it when `valid` is true and MUST reject it otherwise. Runners of the cases above skip this folder. The Java runner is [`MetaSchemaTest.java`](../java/src/test/java/org/oojs/MetaSchemaTest.java), which also checks that every schema in `examples/` and every conformance schema that loads is accepted.
