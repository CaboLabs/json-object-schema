# Phase 3: Language Design

## 1. Overview

OOJS schemas are expressed in JSON. A schema file uses the `.oojs.json` extension. This document describes the design of the OOJS v1.0 language. The normative definition is the [specification](../spec/oojs-spec.md); where they differ, the specification applies.

---

## 2. Schema Document Structure

```json
{
  "$oojs":    "<version>",
  "$id":      "<uri>",
  "$version": "<MAJOR.MINOR.PATCH>",
  "title":    "<string>",
  "description": "<string>",
  "discriminator": "<property-name>",
  "additionalProperties": false,
  "packages": { "<package>": "<file>", ... },
  "package":  "<package>",
  "imports":  [ "<package>", ... ],
  "types":    { "<TypeName>": <TypeDefinition>, ... }
}
```

| Field | Required | Type | Description |
|-------|----------|------|-------------|
| `$oojs` | yes | string | OOJS version. Must be `"1.0"` for this specification. |
| `$id` | yes | string (URI) | Unique identifier of this version of the schema. |
| `$version` | yes | string | `MAJOR.MINOR.PATCH`. |
| `title` | no | string | Human-readable name. |
| `description` | no | string | Human-readable description. |
| `discriminator` | no | string | Name of the discriminator property. Default: `"_type"`. |
| `additionalProperties` | no | boolean | `false` (default): closed world. `true`: undeclared properties are ignored. |
| `packages` | no | object | Map of package name → file, when the schema is split into packages. |
| `package` | with `packages` | string | The package this file defines. |
| `imports` | no | array | The other packages of the same schema referenced by this file. |
| `types` | yes | object | Map of type name → type definition. |

---

## 3. Type Definition

```json
{
  "extends":     "<TypeName>",
  "abstract":    false,
  "discriminatorValue": "<string>",
  "title":       "<string>",
  "description": "<string>",
  "properties":  { "<propName>": <PropertyDefinition>, ... },
  "required":    ["<propName>", ...]
}
```

| Field | Required | Type | Description |
|-------|----------|------|-------------|
| `extends` | no | string | Name of the supertype. `"<package>.<TypeName>"` for a type of an imported package. |
| `abstract` | no | boolean | If `true`, this type cannot be instantiated. Default: `false`. |
| `discriminatorValue` | no | string | Override the discriminator value for this type. Default: the type name. |
| `title` | no | string | Human-readable name. |
| `description` | no | string | Human-readable description. |
| `properties` | no | object | Properties declared directly on this type (not inherited). |
| `required` | no | array | Names of required properties declared on this type. |

**Notes:**
- Property names must be unique within the type's own `properties` map.
- A type must not declare a property with the same name as an inherited property, unless it declares it with `"redefines": true` and only restricts the inherited definition (spec §6.5).
- The discriminator property name is reserved and must not appear in `properties`.
- `required` lists only properties declared in the type itself, including redefined ones. The effective required set of a type is the union of its own `required` list and its supertype's effective required set.

---

## 4. Property Definition

A property definition is one of:

### 4.1 Primitive property

```json
{
  "type":        "<primitive>",
  "title":       "<string>",
  "description": "<string>",
  <constraints>
}
```

Where `<primitive>` is one of: `"string"`, `"integer"`, `"number"`, `"boolean"`, `"null"`.

#### String constraints

| Keyword | Type | Description |
|---------|------|-------------|
| `minLength` | integer ≥ 0 | Minimum number of Unicode code points |
| `maxLength` | integer ≥ 0 | Maximum number of Unicode code points |
| `pattern` | string (regex) | ECMA-262 regular expression the value must match |
| `enum` | array of strings | Value must be one of the listed strings |
| `format` | string | Semantic format hint (e.g., `"date"`, `"email"`, `"uri"`) — informational only in v1.0 |

#### Integer / Number constraints

| Keyword | Type | Description |
|---------|------|-------------|
| `minimum` | number | Inclusive lower bound |
| `maximum` | number | Inclusive upper bound |
| `exclusiveMinimum` | number | Exclusive lower bound |
| `exclusiveMaximum` | number | Exclusive upper bound |
| `multipleOf` | number > 0 | Value must be a multiple of this number |
| `enum` | array of numbers | Value must be one of the listed numbers |

### 4.2 Type reference property

```json
{
  "type":        "<TypeName>",
  "assumedType": "<TypeName>",
  "title":       "<string>",
  "description": "<string>"
}
```

Where `<TypeName>` is a type of this package, or of an imported package (`<package>.<TypeName>`). The property accepts instances of the referenced type **or any concrete subtype** (polymorphic dispatch via discriminator). `assumedType` is optional: the type of a value without discriminator.

### 4.3 Array property

```json
{
  "type":       "array",
  "items":      <PrimitiveProperty | TypeReferenceProperty | IdReferenceProperty>,
  "minItems":   <integer ≥ 0>,
  "maxItems":   <integer ≥ 0>,
  "uniqueItems": <boolean>,
  "title":       "<string>",
  "description": "<string>"
}
```

| Keyword | Required | Type | Description |
|---------|----------|------|-------------|
| `type` | yes | `"array"` | Marks this as an array property |
| `items` | yes | property def | Defines the item type (primitive, type reference or id reference). Not an array. |
| `minItems` | no | integer ≥ 0 | Minimum array length |
| `maxItems` | no | integer ≥ 0 | Maximum array length |
| `uniqueItems` | no | boolean | If `true`, all items must be distinct |

---

### 4.4 Id reference property

```json
{
  "refType":     "<TypeName>",
  "title":       "<string>",
  "description": "<string>"
}
```

The value is a string that identifies an instance of `<TypeName>`. It is checked as a string only, with the optional `minLength`, `maxLength` and `pattern`.

### 4.5 Redefinition

Any property definition may carry `"redefines": true`, to replace an inherited property with a definition that only restricts it (spec §6.5).

---

## 5. Instance Format

An OOJS instance is a JSON object. The root of a document declares the schema, its version and its type:

```json
{
  "$schema":  "<schema $id>",
  "$version": "<schema $version>",
  "_type":    "<TypeName>",
  ...
}
```

The discriminator value is:
- the `discriminatorValue` of the type (if overridden), otherwise
- the name of the type, without its package.

It is required on the root and on embedded objects whose declared type is abstract or has subtypes, unless the property declares `assumedType`.

Instances can also be written as a **graph document**, where objects reference each other:

```json
{
  "$oojs": "1.0",
  "$schema": "<schema $id>",
  "$version": "<schema $version>",
  "objects": {
    "<id>": { "_type": "<TypeName>", "<property>": { "$ref-id": "<id>" } }
  }
}
```

---

## 6. Validation Rules

In summary (the algorithm is in spec §9):

1. Check that the document declares the `$schema` and `$version` of the schema.
2. Resolve the type of each object from the discriminator, or from the schema where it may be omitted. It must be concrete, and the declared type or one of its subtypes.
3. Check that every property of the effective required set is present.
4. In closed-world mode, reject properties that the type does not declare or inherit.
5. Validate each property against its definition, recursively.

---

## 7. Schema Registry and Packages

A **schema registry** is a map from schema `$id` URI to loaded schema. The schemas of a registry are independent: a schema never references another one.

A schema can be split into packages, one file per package. Every file carries the same schema metadata and the list of packages, and loading any of them loads all. A file references the types of its own package by name, and those of an imported package as `<package>.<TypeName>`. Imports are not transitive. Packages may import each other.

---

## 8. Naming Rules

- **Type names** must start with an uppercase letter and contain only alphanumeric characters and underscores (`[A-Z][A-Za-z0-9_]*`).
- **Property names** must start with a lowercase letter or underscore and contain only alphanumeric characters and underscores (`[a-z_][A-Za-z0-9_]*`).
- **Package names** follow the same rules as property names.
- Names are case-sensitive.

---

## 9. Reserved Keywords

The following strings are reserved and must not be used as type names or property names:

`array`, `string`, `integer`, `number`, `boolean`, `null`

---

## 10. Complete Example

### Schema: `clinical.oojs.json`

```json
{
  "$oojs": "1.0",
  "$id": "https://example.org/schemas/clinical",
  "$version": "1.0.0",
  "title": "Clinical Entries",
  "discriminator": "_type",
  "types": {
    "ClinicalEntry": {
      "abstract": true,
      "title": "Clinical Entry",
      "description": "Base type for all clinical entries.",
      "properties": {
        "id":        { "type": "string", "minLength": 1 },
        "timestamp": { "type": "string", "format": "date-time" },
        "subjectId": { "type": "string" }
      },
      "required": ["id", "timestamp", "subjectId"]
    },

    "Observation": {
      "extends": "ClinicalEntry",
      "title": "Observation",
      "properties": {
        "code":  { "type": "string" },
        "value": { "type": "number" },
        "unit":  { "type": "string" }
      },
      "required": ["code", "value"]
    },

    "Diagnosis": {
      "extends": "ClinicalEntry",
      "properties": {
        "icdCode":     { "type": "string", "pattern": "^[A-Z][0-9]{2}(\\.[0-9]{1,4})?$" },
        "description": { "type": "string" },
        "certainty":   { "type": "string", "enum": ["confirmed", "probable", "possible"] }
      },
      "required": ["icdCode", "certainty"]
    },

    "Encounter": {
      "title": "Encounter",
      "properties": {
        "id":       { "type": "string" },
        "patientId":{ "type": "string" },
        "findings": {
          "type": "array",
          "items": { "type": "ClinicalEntry" },
          "minItems": 0
        }
      },
      "required": ["id", "patientId"]
    }
  }
}
```

### Valid instance

```json
{
  "$schema": "https://example.org/schemas/clinical",
  "$version": "1.0.0",
  "_type": "Observation",
  "id": "obs-001",
  "timestamp": "2026-03-29T10:00:00Z",
  "subjectId": "patient-42",
  "code": "8480-6",
  "value": 120,
  "unit": "mmHg"
}
```

### Invalid instance (abstract type)

```json
{
  "$schema": "https://example.org/schemas/clinical",
  "$version": "1.0.0",
  "_type": "ClinicalEntry",
  "id": "entry-001",
  "timestamp": "2026-03-29T10:00:00Z",
  "subjectId": "patient-42"
}
```
Error: `ClinicalEntry` is abstract and cannot be instantiated.

### Invalid instance (missing required inherited property)

```json
{
  "$schema": "https://example.org/schemas/clinical",
  "$version": "1.0.0",
  "_type": "Diagnosis",
  "id": "dx-001",
  "icdCode": "J18.9",
  "certainty": "confirmed"
}
```
Error: missing required property `timestamp` (inherited from `ClinicalEntry`).

---

## 11. Comparison with JSON Schema

The following table shows the OOJS equivalent for common JSON Schema patterns:

| JSON Schema pattern | OOJS equivalent |
|---------------------|-----------------|
| `allOf` + `$ref` for inheritance | `"extends": "SuperType"` |
| Re-declared `type: object` in subtype | Not needed — implied by being a type definition |
| Re-declared `required` in subtype | Not needed — inherited automatically |
| `oneOf` + `discriminator` for polymorphism | Implicit — any type-reference property is polymorphic |
| Manual discriminator mapping | Not needed — resolved from `discriminator` + type name |
| `$defs` for named types | `types` map at schema root |
| `$ref` for type reference | `"type": "TypeName"` in property definition |
| No abstract concept | `"abstract": true` |

---

## 12. JSON Schema Compatibility Output

A Compatible Processor emits equivalent JSON Schema (draft 2020-12). The mapping is defined in spec §13.
