# Object-Oriented JSON Schema (OOJS) Specification

**Version:** 1.0-draft
**Status:** Draft
**Date:** 2026-03-31

---

## Abstract

This document specifies the Object-Oriented JSON Schema (OOJS) language, version 1.0. OOJS is a JSON-based schema language for expressing object-oriented type hierarchies with single inheritance, abstract types, and polymorphic dispatch. It is designed to address the structural limitations of JSON Schema when modeling class hierarchies and to produce output compatible with JSON Schema draft 2020-12.

---

## Table of Contents

1. [Introduction](#1-introduction)
2. [Conventions and Terminology](#2-conventions-and-terminology)
3. [Data Model](#3-data-model)
4. [Schema Document](#4-schema-document)
5. [Type Definitions](#5-type-definitions)
6. [Property Definitions](#6-property-definitions)
7. [Discriminator](#7-discriminator)
8. [Instance Model](#8-instance-model)
   - 8.1 [Instance](#81-instance)
   - 8.2 [Discriminator Presence](#82-discriminator-presence)
   - 8.3 [Property Set](#83-property-set)
   - 8.4 [Closed-World Mode (default)](#84-closed-world-mode-default)
   - 8.5 [Open-World Mode](#85-open-world-mode)
   - 8.6 [Object Relationships](#86-object-relationships)
   - 8.7 [Has-One and Has-Many](#87-has-one-and-has-many)
   - 8.8 [Vertical Relationships (Hierarchical / Embedded)](#88-vertical-relationships-hierarchical--embedded)
   - 8.9 [Horizontal Relationships (Non-Hierarchical / Reference by ID)](#89-horizontal-relationships-non-hierarchical--reference-by-id)
   - 8.10 [Choosing Between Vertical and Horizontal](#810-choosing-between-vertical-and-horizontal)
   - 8.11 [Unidirectional and Bidirectional Relationships](#811-unidirectional-and-bidirectional-relationships)
   - 8.12 [Graph Document Format](#812-graph-document-format)
   - 8.13 [Cycles in the Object Model](#813-cycles-in-the-object-model)
   - 8.14 [Schema and Version Declaration](#814-schema-and-version-declaration)
9. [Validation](#9-validation)
10. [Schema Registry and Packages](#10-schema-registry-and-packages)
11. [Naming Rules](#11-naming-rules)
12. [Conformance](#12-conformance)
13. [JSON Schema Compatibility](#13-json-schema-compatibility)
14. [IANA Considerations](#14-iana-considerations)
15. [Security Considerations](#15-security-considerations)

[Appendix B — Implementation Rules (Normative)](#appendix-b)

[Appendix C — Migrating from JSON Schema (Informative)](#appendix-c)

[Appendix D — Future Work (Informative)](#appendix-d)

---

<a id="sec-1"></a>
## 1. Introduction

<a id="sec-1-1"></a>
### 1.1 Motivation

JSON Schema [JSON-SCHEMA] is widely used for validating JSON documents. However, it offers no first-class support for object-oriented modeling concepts: inheritance, abstract types, and polymorphic dispatch require verbose workarounds using `allOf`, `oneOf`, and OpenAPI-vendor-extensions. These workarounds have well-documented failure modes:

- `additionalProperties: false` combined with `allOf`-based inheritance rejects subtype properties as "additional", requiring the `unevaluatedProperties` keyword (the most complex keyword in JSON Schema) to fix.
- `oneOf`-based polymorphism validates all branches sequentially (O(N) in the number of subtypes), producing unactionable error messages when validation fails.
- No mechanism exists to declare a type as abstract (non-instantiable).
- Inherited `required` constraints are not automatically propagated to subtypes.
- JSON Schema defines no metadata in the data: a JSON document does not state which schema it conforms to, nor which version of it. The association is left outside the document (a `describedby` link or a media type parameter), and schemas themselves have no version field: versions are told apart only by giving each one a different `$id`, by convention. Data can therefore be validated against a schema, or a schema version, it was never created for, and nothing in the document shows the mismatch. OOJS formalizes this metadata layer: every schema declares a `$version` ([§4.7](#sec-4-7)), each released version has its own `$id`, and every document declares the `$schema` and `$version` it conforms to ([§8.14](#sec-8-14)), which validation checks before anything else.
- JSON and JSON Schema assume all inter-object relationships are expressed through embedding: a child object is always nested inside its parent. This conflates two distinct OO concepts — composition (the parent owns the child) and association (the parent merely references an independently-existing object). Non-owning associations, where the referenced object has its own lifecycle and may be shared across multiple owners, cannot be expressed structurally in JSON without reducing the reference to an opaque identifier whose type and validity are invisible to the schema.

OOJS provides a compact, formally specified alternative with these constructs as first-class concepts.

<a id="sec-1-2"></a>
### 1.2 Design Principles

1. **Minimal syntax** — express OO constructs with the fewest keywords possible.
2. **Unambiguous semantics** — every schema has exactly one valid interpretation.
3. **O(1) polymorphic dispatch** — type identification via a discriminator field, not exhaustive branch matching.
4. **JSON Schema compatibility** — a conforming OOJS processor can emit equivalent JSON Schema 2020-12.
5. **JSON format** — schemas are valid JSON documents requiring no new parser.
6. **Decidable validation** — validation of any finite instance against any schema terminates.

<a id="sec-1-3"></a>
### 1.3 Scope

This specification defines:
- The OOJS schema document format
- Type and property definition syntax
- Property redefinition: a subtype restricting an inherited property ([§6.5](#sec-6-5))
- Discriminator and polymorphic dispatch rules
- Instance validity conditions
- Packages within a schema, and references between them
- Mapping to JSON Schema 2020-12

Out of scope for v1.0:
- Multiple inheritance / mixin types
- Generics / parameterized types
- Changing an inherited property other than by restricting it, including renaming or removing it ([Appendix D](#appendix-d))
- Cross-property invariants
- Binary or non-JSON encodings

---

<a id="sec-2"></a>
## 2. Conventions and Terminology

The key words "MUST", "MUST NOT", "REQUIRED", "SHALL", "SHALL NOT", "SHOULD", "SHOULD NOT", "RECOMMENDED", "MAY", and "OPTIONAL" in this document are to be interpreted as described in [RFC2119].

**JSON**: The JavaScript Object Notation data interchange format, as specified in [RFC8259].

**JSON value**: One of: JSON object, JSON array, JSON string, JSON number, JSON boolean (`true` or `false`), or `null`.

**Schema**: A JSON document conforming to this specification that defines a set of named types.

**Type**: A named structural definition in a schema.

**Instance**: A JSON value being validated against a schema.

**Supertype**: A type from which another type inherits.

**Subtype**: A type that inherits from another type.

**Concrete type**: A type that is not abstract; instances may claim this type.

**Abstract type**: A type that cannot be directly instantiated; it serves only as a base for subtypes.

**Discriminator property**: A JSON object property that carries the type name of an instance.

**Validator**: A processor that checks an instance against a schema.

**Schema registry**: A collection of loaded schemas indexed by their `$id` URI.

**Package**: A named part of a schema that groups some of its types, defined in its own file (see [§4.4](#sec-4-4)). Also known as a namespace or component.

**Schema scope**: The set of types that exist for a schema: all the types of all its packages, and nothing else (see [§10.5](#sec-10-5)).

**Effective required set**: For a type T, the union of all `required` arrays in T's inheritance chain (from root to T inclusive).

**Effective property set**: For a type T, the properties declared in T's inheritance chain, where a property redefined in a subtype replaces the inherited definition (see [§6.5](#sec-6-5)).

**Redefinition**: A property declared with `"redefines": true` in a subtype, which replaces an inherited property of the same name with a definition that only restricts it (see [§6.5](#sec-6-5)).

---

<a id="sec-3"></a>
## 3. Data Model

<a id="sec-3-1"></a>
### 3.1 Primitive Types

OOJS defines the following primitive types, aligned with the JSON type system:

| OOJS type | JSON representation | Notes |
|-----------|--------------------|----|
| `string`  | JSON string | Unicode (UTF-8) |
| `integer` | JSON number with no fractional part | Arbitrary precision |
| `number`  | JSON number | IEEE 754 double or arbitrary precision |
| `boolean` | `true` or `false` | |
| `null`    | `null` | |

A JSON number `42` is valid for both `integer` and `number`. A JSON number `42.5` is valid only for `number`.

The primitive type names and the `integer`/`number` distinction are adopted directly from [JSON-SCHEMA]. The underlying JSON value types (`string`, `number`, `boolean`, `null`) are defined in [RFC8259].

<a id="sec-3-2"></a>
### 3.2 Array Types

An array type is an ordered, homogeneous collection of values of a single item type. The item type may be a primitive type or a named type reference. JSON arrays are defined in [RFC8259]; OOJS restricts them to a single item type (homogeneous arrays), which is a stricter constraint than JSON itself imposes.

<a id="sec-3-3"></a>
### 3.3 Type References

A type reference names a type defined in the same schema: in the same package, or in a package it imports. References are resolved by the schema registry at schema load time. A type reference in a property definition enables polymorphic dispatch: the property accepts instances of the referenced type or any concrete subtype thereof that is in the scope of the schema validated against ([§10.5](#sec-10-5)).

<a id="sec-3-4"></a>
### 3.4 Type Hierarchy

Types within a schema form a type hierarchy — a forest of directed trees where each edge connects a subtype to its supertype. The following conditions MUST hold:

1. A type has at most one declared supertype (single inheritance).
2. The supertype relation is acyclic (no type is its own ancestor).
3. Abstract types may appear anywhere in the hierarchy.
4. Concrete types may extend abstract or concrete types.

---

<a id="sec-4"></a>
## 4. Schema Document

<a id="sec-4-1"></a>
### 4.1 Structure

An OOJS schema document MUST be a JSON object with the following members:

```
{
  "$oojs":                <string>,      REQUIRED
  "$id":                  <string>,      REQUIRED
  "$version":             <string>,      REQUIRED
  "title":                <string>,      OPTIONAL
  "description":          <string>,      OPTIONAL
  "discriminator":        <string>,      OPTIONAL, default: "_type"
  "additionalProperties": <boolean>,     OPTIONAL, default: false
  "packages":             <object>,      OPTIONAL
  "package":              <string>,      REQUIRED if "packages" is present
  "imports":              <array>,       OPTIONAL, only if "packages" is present
  "types":                <object>       REQUIRED
}
```

The `title` and `description` fields are adopted from [JSON-SCHEMA] with the same semantics: they are human-readable annotations and do not affect validation. The `title` also serves as the schema's human-readable name; together with `$version` it forms the schema's semantic identity ([§4.7](#sec-4-7)).

`additionalProperties: false` (the default) enables closed-world validation: properties not declared in the effective property set are rejected (see [§8.4](#sec-8-4)). `additionalProperties: true` enables open-world mode: undeclared properties are silently ignored (see [§8.5](#sec-8-5)). This field applies to all types in the schema. Individual types cannot override it in v1.0.

Additional members not defined in this specification SHOULD be ignored by conforming processors (open extension model at the document level).

<a id="sec-4-2"></a>
### 4.2 `$oojs`

The value MUST be the string `"1.0"`. A processor that does not support the declared version MUST report a schema load error.

`$oojs` is the version of this specification that the schema document is written in. It is unrelated to `$version` ([§4.7](#sec-4-7)), the version of the schema itself.

<a id="sec-4-3"></a>
### 4.3 `$id`

The value MUST be a URI as defined in [RFC3986]. It MUST be unique within any schema registry. Two schemas with the same `$id` MUST NOT be loaded into the same registry simultaneously.

The `$id` URI SHOULD use the `https` scheme for publicly accessible schemas and MAY use any URI scheme for private schemas.

The `$id` is the schema's technical identity, and it identifies one version of the schema: each released version of a schema MUST have its own `$id`, and a `$id` MUST NOT be reused for a document with a different `$version` ([§4.7](#sec-4-7)). The version MAY be part of the URI, e.g. `https://example.org/schemas/pets/1.2.3`.

<a id="sec-4-4"></a>
### 4.4 `packages`, `package` and `imports`

A schema describes one object model. It is written either as a single schema document that declares all its types, or split into packages, with one schema document (file) per package. A single-document schema has none of `packages`, `package` or `imports`.

In a schema split into packages, every file carries:

- `packages`: a non-empty JSON object listing all the packages of the schema. Each key is a package name (see [§11.3](#sec-11-3)) and each value is the path of that package's file. Paths are relative to the schema's directory, use `/` as separator, and MUST NOT be absolute or contain `.` or `..` segments. Two packages MUST NOT share a file.
- `package`: the name of the package this file defines. It MUST be a key of `packages`.
- `imports`: an array with the names of the other packages of the same schema whose types this file references. It MAY be omitted when there are none. Each entry MUST be a key of `packages`, without duplicates.

All top-level members of a file other than `package`, `imports` and `types` are **schema metadata**. Schema metadata, including `$id`, `$version` and `packages`, MUST be identical in all the files of the schema. There is no main file: any file of the schema identifies the schema and lists all its files.

Example, a schema with two packages. `core.oojs.json`:
```json
{
  "$oojs": "1.0",
  "$id": "https://example.org/schemas/shop",
  "$version": "1.0.0",
  "packages": {
    "core":    "core.oojs.json",
    "billing": "billing.oojs.json"
  },

  "package": "core",
  "types": {
    "Entity": {
      "abstract": true,
      "properties": { "id": { "type": "string" } }
    }
  }
}
```

`billing.oojs.json`:
```json
{
  "$oojs": "1.0",
  "$id": "https://example.org/schemas/shop",
  "$version": "1.0.0",
  "packages": {
    "core":    "core.oojs.json",
    "billing": "billing.oojs.json"
  },

  "package": "billing",
  "imports": ["core"],
  "types": {
    "Invoice": {
      "extends": "core.Entity",
      "properties": { "amount": { "type": "number" } }
    }
  }
}
```

The types of an imported package are referenced as `<package>.<TypeName>`, in `extends`, `type` and `refType`. A file references the types of its own package by their unqualified name. Imports are not transitive: a file MUST import every other package it references. Packages MAY import each other.

`imports` only names packages of the same schema. A schema MUST NOT reference the types of another schema.

<a id="sec-4-5"></a>
### 4.5 `discriminator`

The discriminator property name used by this schema. MUST be a valid JSON string. The default value is `"_type"`.

The discriminator name MUST NOT be the same as any property name declared in any type within the schema (see also [§5.5](#sec-5-5)).

<a id="sec-4-6"></a>
### 4.6 `types`

MUST be a JSON object with at least one member. Each key is a type name (see [§11](#sec-11)). Each value is a type definition object (see [§5](#sec-5)).

Type names MUST be unique within a schema.

---

<a id="sec-4-7"></a>
### 4.7 `$version`

The version of the schema. The value MUST be a string of the form `MAJOR.MINOR.PATCH`, where each part is a non-negative decimal integer without leading zeros, i.e. it matches:

```
^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$
```

Pre-release and build suffixes (`-beta`, `+build`) are not allowed. A processor MUST report a schema load error if `$version` is absent or malformed.

Versions follow Semantic Versioning [SEMVER], applied to the data the schema accepts:

- **MAJOR** — a change after which data valid against the previous version may be invalid, e.g. removing a type or property, adding a required property, tightening a constraint, or adding a subtype to a type, which makes the discriminator required on embedded objects of that type ([§7.2](#sec-7-2)).
- **MINOR** — a backward-compatible addition: data valid against the previous version remains valid, e.g. a new type or a new optional property.
- **PATCH** — a change that does not affect validation, e.g. corrected `title` or `description` text.

A released version is immutable: any change produces a new version, with a new `$id` ([§4.3](#sec-4-3)). Data created for a version remains valid against that version and is not re-validated against later ones; data migrated to a new version is updated to that version's rules and re-declares its `$schema` and `$version` ([§8.14](#sec-8-14)).

The `$id` is the schema's technical identity and is globally unique. The `title` together with the `$version` (e.g. "openEHR Data Types 1.0.2") is its semantic identity for people; it is not guaranteed to be unique, but helps manage the versions of different schemas. A processor MAY let callers select a loaded schema by `title` and `$version`; if more than one loaded schema has that pair, it MUST report an ambiguity error and MUST NOT pick one ([§10.5](#sec-10-5)).

<a id="sec-5"></a>
## 5. Type Definitions

<a id="sec-5-1"></a>
### 5.1 Structure

A type definition is a JSON object with the following members:

```
{
  "extends":            <string>,        OPTIONAL
  "abstract":           <boolean>,       OPTIONAL, default: false
  "discriminatorValue": <string>,        OPTIONAL
  "title":              <string>,        OPTIONAL
  "description":        <string>,        OPTIONAL
  "properties":         <object>,        OPTIONAL
  "required":           <array>,         OPTIONAL, default: []
}
```

A type definition with no `properties` and no `extends` is valid (an empty concrete type).

<a id="sec-5-2"></a>
### 5.2 `extends`

When present, the value MUST be one of:
- The name of a type declared in the same package, or in the same file for a single-document schema: `"Animal"`
- A qualified name of a type declared in an imported package of the same schema: `"<package>.<TypeName>"` (e.g., `"core.Entity"`)

A type MUST NOT extend a type of another schema. To add a subtype to a type of an existing schema, a new version of that schema is created ([Appendix B.3](#sec-b-3)).

The referenced type MUST exist. The `extends` relationship MUST NOT create a cycle, within a package or across packages.

**Semantics**: All properties and effective required set of the supertype are available on the subtype.

<a id="sec-5-3"></a>
### 5.3 `abstract`

When `true`, no instance MAY claim this type as its discriminator value. The type serves only as a base for subtypes.

An abstract type MAY be used as the declared type of a property. In that case, only concrete subtypes of that abstract type are valid values for the property.

<a id="sec-5-4"></a>
### 5.4 `discriminatorValue`

Overrides the discriminator value for this type. When absent, the discriminator value defaults to the type name as declared in the `types` map, without the package name (see [§7.3](#sec-7-3)).

The discriminator value MUST be unique across all the types of a schema, in all its packages. Different schemas MAY use the same discriminator values (see [§7.4](#sec-7-4) for the uniqueness rule and [§10.2](#sec-10-2) for when it is enforced).

<a id="sec-5-5"></a>
### 5.5 `properties`

A JSON object whose keys are property names (see [§11](#sec-11)) and values are property definitions (see [§6](#sec-6)). The keyword `properties` is adopted from [JSON-SCHEMA] with the same meaning: a map from property name to property definition. Unlike [JSON-SCHEMA], OOJS does not allow a property to be re-declared across the inheritance chain by accident: a subtype can only replace an inherited property by declaring it with `"redefines": true`, and the replacement must restrict the inherited definition (see [§6.5](#sec-6-5)).

The following conditions MUST hold:
- A property name MUST NOT be the same as the schema's discriminator property name.
- A property name declared in a type MUST NOT be the same as any property name in the type's supertype's effective property set (inherited from the supertype chain), unless the property is declared with `"redefines": true` ([§6.5](#sec-6-5)). A property with `"redefines": true` MUST be inherited.
- A property name MUST be unique within the type's own `properties` object.

<a id="sec-5-6"></a>
### 5.6 `required`

An array of strings. Each string MUST be the name of a property declared in this type's own `properties` map. Listing inherited property names in a subtype's `required` is NOT permitted (they are already required if declared required in the parent). A property redefined in this type ([§6.5](#sec-6-5)) is declared in this type's `properties`, so it MAY be listed, which makes an optional inherited property required. Listing a redefined property that a supertype already requires is a schema error.

The keyword `required` is adopted from [JSON-SCHEMA]. The key difference is that in OOJS `required` lists only properties declared on this specific type; inherited required constraints are automatically propagated through the `effectiveRequired` computation (see [§9.5](#sec-9-5)) rather than being repeated in subtype definitions.

The effective required set of a type T is computed as:

```
effectiveRequired(T) =
  if T has no supertype:
    T.required
  else:
    effectiveRequired(T.supertype) ∪ T.required
```

---

<a id="sec-6"></a>
## 6. Property Definitions

A property definition is a JSON object whose kind is determined by one of two mutually exclusive keywords:

- **`"type"`** — present in `PrimitiveProperty`, `TypeRefProperty`, and `ArrayProperty`.
- **`"refType"`** — present exclusively in `IdRefProperty`.

A property definition MUST contain exactly one of `"type"` or `"refType"`. A definition that contains both or neither is a schema error.

<a id="sec-6-1"></a>
### 6.1 Primitive Property

```json
{
  "type":        "<primitive>",
  "title":       "<string>",
  "description": "<string>",
  <constraints>
}
```

Where `<primitive>` ∈ { `"string"`, `"integer"`, `"number"`, `"boolean"`, `"null"` }. These type names are the same as in [JSON-SCHEMA]. The `title` and `description` fields are adopted from [JSON-SCHEMA] as human-readable annotations.

<a id="sec-6-1-1"></a>
#### 6.1.1 String Constraints

All string constraint keywords are adopted from [JSON-SCHEMA] with identical semantics and the same type requirements.

| Keyword | Type | Constraint | JSON Schema ref |
|---------|------|-----------|----------------|
| `minLength` | integer ≥ 0 | `len(value) >= minLength` (Unicode code points) | [JSON-SCHEMA §6.3.1](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.3.1) |
| `maxLength` | integer ≥ 0 | `len(value) <= maxLength` | [JSON-SCHEMA §6.3.2](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.3.2) |
| `pattern` | string | ECMA-262 [ECMA-262] regex; value must produce a match | [JSON-SCHEMA §6.3.3](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.3.3) |
| `enum` | non-empty array of strings | value must equal one element ([§6.6](#sec-6-6)) | [JSON-SCHEMA §6.1.2](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.1.2) |
| `format` | string | Semantic hint; informational in v1.0 | [JSON-SCHEMA §7.3](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-7.3) |

String length is measured in Unicode code points, consistent with [JSON-SCHEMA]. The `pattern` value MUST be a valid ECMA-262 [ECMA-262] regular expression.

When both `minLength` and `maxLength` are present, `minLength` MUST be ≤ `maxLength`.

<a id="sec-6-1-2"></a>
#### 6.1.2 Number / Integer Constraints

All numeric constraint keywords are adopted from [JSON-SCHEMA] with identical semantics.

| Keyword | Type | Constraint | JSON Schema ref |
|---------|------|-----------|----------------|
| `minimum` | number | `value >= minimum` | [JSON-SCHEMA §6.2.4](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.2.4) |
| `maximum` | number | `value <= maximum` | [JSON-SCHEMA §6.2.2](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.2.2) |
| `exclusiveMinimum` | number | `value > exclusiveMinimum` | [JSON-SCHEMA §6.2.5](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.2.5) |
| `exclusiveMaximum` | number | `value < exclusiveMaximum` | [JSON-SCHEMA §6.2.3](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.2.3) |
| `multipleOf` | number > 0 | `value % multipleOf == 0` | [JSON-SCHEMA §6.2.1](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.2.1) |
| `enum` | non-empty array of numbers | value must equal one element ([§6.6](#sec-6-6)) | [JSON-SCHEMA §6.1.2](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.1.2) |

`minimum` and `exclusiveMinimum` MUST NOT both be present. `maximum` and `exclusiveMaximum` MUST NOT both be present.

When both a lower bound and upper bound are present, the lower bound MUST be less than the upper bound.

<a id="sec-6-1-3"></a>
#### 6.1.3 Boolean and Null Constraints

No constraints are defined for `boolean` or `null` primitive types. This is consistent with [JSON-SCHEMA], which also defines no validation keywords specific to these types.

<a id="sec-6-2"></a>
### 6.2 Type Reference Property

```json
{
  "type":        "<TypeName>",
  "assumedType": "<TypeName>",
  "title":       "<string>",
  "description": "<string>"
}
```

`<TypeName>` MUST resolve to a type of the same schema. It MAY be:
- A name declared in the current schema: `"Animal"`
- A qualified name from an imported package of the same schema: `"core.Entity"`

**Polymorphism**: A type reference property is implicitly polymorphic. The property accepts any instance whose discriminator value resolves to the referenced type or any concrete subtype thereof.

<a id="sec-6-2-1"></a>
#### 6.2.1 `assumedType`

`assumedType` is OPTIONAL. It names the type of a value of the property that does not carry the discriminator.

```json
"name": { "type": "Text", "assumedType": "Text" }
```

With `CodedText` extending `Text`, this property accepts `{ "value": "a" }` as a `Text`, and `{ "_type": "CodedText", "value": "a", "code": "1" }` as a `CodedText`. Without `assumedType`, the first value would be rejected with `MISSING_DISCRIMINATOR`, because `Text` has subtypes.

Schema rules. A schema that violates any of them MUST be rejected when it is loaded:

1. `assumedType` MAY appear only on a type reference property, including a type reference used as the `items` of an array property. It MUST NOT appear on a primitive property, on an array property itself, or on an id reference property.
2. The declared `type` MUST have subtypes ([§7.2](#sec-7-2)). If it has none, the assumed type could only be the declared type, and the discriminator can already be omitted.
3. The value MUST be a string that resolves as a type reference, with the same rules as `type`.
4. The assumed type MUST be concrete, and MUST be the declared type or one of its subtypes. The declared type itself MAY be abstract.

Validation rules:

1. If the discriminator is absent from a value of the property, the value MUST be validated as the assumed type, with the same rules as if it named that type, including closed-world or open-world handling of undeclared properties.
2. A validator MUST NOT try any other type, whether the value is valid as the assumed type or not.
3. If the discriminator is present, including with the value `null`, `assumedType` has no effect.
4. `assumedType` applies only to values of the property that declares it. It is inherited with the property, and does not apply to other properties of the same declared type, including properties nested in the value.

`assumedType` corresponds to the fallback type rule used in JSON Schemas for polymorphic attributes; see [Appendix C](#appendix-c) for examples on both sides.

> **Note**: a producer that means another type and omits the discriminator has produced data with a different meaning, or invalid data. For example, a `CodedText` written without `_type` in the property above is a `Text` with an undeclared property `code`: rejected in closed-world mode, and accepted with `code` ignored in open-world mode. Detecting this is outside the scope of validation.

> **Schema evolution**: adding an `assumedType` to a property keeps existing valid data valid. Removing it, or changing it to another type, is a breaking change.

<a id="sec-6-3"></a>
### 6.3 Array Property

```json
{
  "type":        "array",
  "items":       <PrimitiveProperty | TypeReferenceProperty>,
  "minItems":    <integer ≥ 0>,
  "maxItems":    <integer ≥ 0>,
  "uniqueItems": <boolean>,
  "title":       "<string>",
  "description": "<string>"
}
```

The keywords `items`, `minItems`, `maxItems`, and `uniqueItems` are adopted from [JSON-SCHEMA §6.4](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.4) with identical semantics.

| Keyword | Required | Notes | JSON Schema ref |
|---------|----------|-------|----------------|
| `type` | REQUIRED | Must be `"array"` | — |
| `items` | REQUIRED | Item type definition (inline primitive or type ref) | [JSON-SCHEMA §10.3.1.2](https://json-schema.org/draft/2020-12/json-schema-core.html#section-10.3.1.2) |
| `minItems` | OPTIONAL | Default: 0 | [JSON-SCHEMA §6.4.2](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.4.2) |
| `maxItems` | OPTIONAL | Default: unbounded | [JSON-SCHEMA §6.4.3](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.4.3) |
| `uniqueItems` | OPTIONAL | Default: `false`. When `true`, no two items may be equal ([§6.6](#sec-6-6)) | [JSON-SCHEMA §6.4.1](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.4.1) |

When both `minItems` and `maxItems` are present, `minItems` MUST be ≤ `maxItems`.

The `items` object MUST NOT itself be an array property (no nested arrays in v1.0).

A type reference used as `items` MAY declare `assumedType` ([§6.2.1](#sec-6-2-1)), which applies to each item.

The `items` object MAY be an `IdRefProperty` (see [§6.4](#sec-6-4)), in which case each array element is a string ID rather than an embedded object.

<a id="sec-6-4"></a>
### 6.4 Id Reference Property

```json
{
  "refType":     "<TypeName>",
  "title":       "<string>",
  "description": "<string>",
  "minLength":   <integer ≥ 0>,
  "maxLength":   <integer ≥ 0>,
  "pattern":     "<string>"
}
```

An `IdRefProperty` declares a **typed horizontal reference**: the property value in a JSON instance is a string, an identifier or a URI, that refers to an instance of `<TypeName>`. The referenced instance is not part of the value, and OOJS does not say where it is: it can be in another document, in a database, or in another system. The schema records the target type explicitly. `refType` appears only in the schema; the instance holds just the string.

**What is validated, and what is not.** A validator checks that the value is a string, and the string constraints below. It does NOT check that the string identifies anything, that the referenced instance exists, or that it is an instance of `<TypeName>` (or of one of its subtypes). It does not follow the reference. Referential integrity and the type of the referenced instance are the responsibility of the application that resolves the reference. For the schema, `<TypeName>` states the intended target type, which tools can use (documentation, code generation, [§13](#sec-13)), and which the application can check when it resolves the reference.

This is different from a reference inside a graph document ([§8.12](#sec-8-12)), which is written as `{ "$ref-id": "..." }` on a property declared with `type`, and which the validator resolves against the objects of the same document.

`<TypeName>` follows the same resolution rules as `type` in [§6.2](#sec-6-2):
- A name declared in the current schema: `"Car"`
- A qualified name from an imported package of the same schema: `"fleet.Car"`

The target type MUST exist in the same schema. Unresolved `refType` references are reported as load errors, exactly like unresolved `type` references (see [§10.2](#sec-10-2) step 5).

**String constraints** from [§6.1.1](#sec-6-1-1) (`minLength`, `maxLength`, `pattern`) MAY be applied to constrain the format of the ID string. They are the only means the schema has to restrict what a reference looks like. For example, a reference that is a URI of a resource of another system:

```json
"subject": { "refType": "Patient", "pattern": "^https?://" }
```

The string is checked against the pattern. Whether that URI leads to a `Patient` is not checked. `enum` is intentionally excluded — individual ID values are application data, not schema-level constants.

**Has-many via `refType`**: an array whose items are `IdRefProperty` expresses a typed has-many horizontal relationship. Each array element is a string ID:

```json
"cars": {
  "type":  "array",
  "items": { "refType": "Car" }
}
```

A valid instance value: `"cars": ["car-001", "car-002"]`

**Rationale**: without `IdRefProperty`, a horizontal relationship can only be expressed as a plain `{ "type": "string" }` property. This loses the target type from the schema, forces an `xxxId` naming convention that diverges from the OO model, and prevents tooling from understanding the relationship. `IdRefProperty` keeps the OO property name, records the target type, and still validates only the string ID.

---

<a id="sec-6-5"></a>
### 6.5 Property Redefinition

A subtype MAY replace a property it inherits with a more restrictive definition of the same name. This is the **redefinition** of a property (in UML, `{redefines}`). The redefining property is declared in the subtype's `properties` map with the keyword `redefines` set to `true`:

```json
"Party": {
  "extends": "Locatable",
  "properties": {
    "uid": { "type": "HierObjectId", "redefines": true }
  },
  "required": ["uid"]
}
```

`redefines` is a boolean, OPTIONAL, and valid on every kind of property definition ([§6.1](#sec-6-1) to [§6.4](#sec-6-4)) but not on the `items` of an array. `"redefines": false` is the same as omitting it.

The keyword separates two intents that are different in a model: **declaring** a new property and **redefining** an inherited one. Hence:

1. A property declared without `redefines` MUST NOT have the name of a property of the supertype's effective property set. Accidental name collisions stay load errors.
2. A property declared with `"redefines": true` MUST have the name of a property of the supertype's effective property set. Otherwise it is a load error.
3. The redefinition is **complete**, not a patch: it is a full property definition that replaces the inherited one. It does not inherit any keyword from it, and every keyword of the inherited definition that restricts values has to be stated again (see the example below). Validators use the redefinition as written and never combine it with the definition it replaces.

**Substitutability.** The redefinition MUST only restrict the inherited definition: every value valid for the redefined property MUST also be valid for the inherited one. A loader MUST reject a redefinition that does not satisfy the following rules, with a load error. Each redefinition is compared with the effective definition of the nearest supertype that has the property, so a chain of redefinitions is checked one step at a time.

| Kind | Rule |
|------|------|
| Kind of definition | The kind MUST NOT change: a primitive stays a primitive, a type reference stays a type reference, an array an array, an id reference an id reference. The only exception is `number`, which MAY be redefined as `integer`. |
| Type reference (`type`) | The new type MUST be the inherited type or one of its subtypes. |
| Id reference (`refType`) | The new `refType` MUST be the inherited one or one of its subtypes. |
| `assumedType` | It MUST be kept as inherited, and MUST NOT be added if the inherited definition has none (both would change which instances are valid). |
| String constraints | `minLength` MUST be present and not lower, `maxLength` present and not higher, if the inherited definition has them. `pattern` and `format`, if inherited, MUST be repeated unchanged. |
| Numeric constraints | The lower and upper bounds MUST be at least as tight as the inherited ones (`minimum`, `exclusiveMinimum`, `maximum`, `exclusiveMaximum`). `multipleOf`, if inherited, MUST be present and a multiple of the inherited one. |
| `enum` | If inherited, it MUST be present and a subset of the inherited one. |
| Arrays | `minItems` MUST NOT be lower, `maxItems` (if inherited) MUST be present and not higher, `uniqueItems` (if inherited as `true`) MUST be `true`. The rules above apply to `items`. |
| Requiredness | An optional property MAY become required by listing it in the type's `required` ([§5.6](#sec-5-6)). A required property cannot become optional: the effective required set is a union ([§5.6](#sec-5-6)). |

`title` and `description` MAY differ.

**Example: a complete redefinition.** The inherited `code` is a string of 1 to 10 characters. `Narrow` restricts it to 1 to 5 characters:

```json
"Wide": {
  "properties": {
    "code": { "type": "string", "minLength": 1, "maxLength": 10 }
  }
},
"Narrow": {
  "extends": "Wide",
  "properties": {
    "code": { "type": "string", "minLength": 1, "maxLength": 5, "redefines": true }
  }
}
```

`minLength` is stated again, with the same value, because the redefinition does not inherit it. The next definition is a load error, because without `minLength` a value of 0 characters would be valid for `Narrow.code` and not for `Wide.code`:

```json
"Narrow": {
  "extends": "Wide",
  "properties": {
    "code": { "type": "string", "maxLength": 5, "redefines": true }
  }
}
```

A redefinition that is a patch, stating only what changes, is a possible future extension (see [Appendix D](#appendix-d)).

**Requiredness.** `required` ([§5.6](#sec-5-6)) lists the properties a type declares itself, and a redefined property counts as declared by the type that redefines it. This is how a subtype makes an optional inherited property mandatory:

```json
"Locatable": {
  "properties": { "name": { "type": "string" }, "uid": { "type": "UidBasedId" } }
},
"Party": {
  "extends": "Locatable",
  "properties": { "uid": { "type": "HierObjectId", "redefines": true } },
  "required": ["uid"]
}
```

`uid` is optional in `Locatable` and mandatory in `Party` and in its subtypes. The effective required set of `Party` is the required set of `Locatable` plus `uid`. Thus:

- `required` MAY list `uid` in `Party` because `Party` redefines it. It MUST NOT list `name`: `Party` inherits `name` without redefining it.
- If `Locatable` already required `uid`, `Party` MUST NOT list it again: it is already required, and it would be reported as missing twice.
- A subtype cannot make a required property optional. Redefinition only restricts, and the effective required set only grows.
- A redefinition without `required` leaves the requiredness as inherited.

**Top types.** OOJS does not define a top type (a type that every type extends, such as `Any`, `Object` or `BasicObject` in various languages). A model that has one declares it as a type of its own schema, with the name it has in that model, and the types of the model extend it. A property declared with that type can then be redefined in subtypes like any other.

**Effect on validation.** An instance is validated against the effective property set of the type given by its discriminator. For a redefined property that set holds the redefinition, so the restriction applies to instances of the subtype and its own subtypes, in any position where they appear, and not to instances of the supertype or of its other subtypes. Sibling subtypes MAY redefine the same property in unrelated ways. Whether the discriminator is required for a value ([§7.2](#sec-7-2)) is decided from the redefined declared type.

**Not covered.** A redefinition cannot rename a property or remove it (see [Appendix D](#appendix-d)).

<a id="sec-6-6"></a>
### 6.6 Equality of JSON Values

`enum` ([§6.1.1](#sec-6-1-1), [§6.1.2](#sec-6-1-2)) and `uniqueItems` ([§6.3](#sec-6-3)) compare instance values. Two JSON values are equal as follows, which is the equality of [JSON-SCHEMA]:

| Values | Equal when |
|--------|------------|
| numbers | they have the same **mathematical value**, whatever their notation |
| strings | they have the same sequence of Unicode code points |
| `true`, `false`, `null` | they are the same literal |
| objects | they have the same property names, and the values of each name are equal. The order of the properties does not matter |
| arrays | they have the same length and the items at each position are equal. The order of the items matters |

A value of one kind is never equal to a value of another kind: the string `"1"`, the number `1`, `true` and `null` are four different values.

**Numbers.** JSON has one number type: whether a number is written as an integer or with a fraction or an exponent is notation, not part of the value. `1`, `1.0`, `1.00`, `1e0` and `1E+0` are the same value, `100` and `1e2` are the same value, `0.1` and `0.10` are the same value, and `0` and `-0` are the same value. Numbers MUST NOT be compared as binary floating-point values: `9007199254740993` and `9007199254740992` are different values, and so are `0.1` and `0.1000000000000000055511151231257827`, even though a 64-bit floating-point number cannot tell them apart. A processor compares numbers as decimal values of unlimited precision, or as exactly as its number representation allows.

A processor that reads a number into a representation that cannot hold all its digits (for example a 64-bit floating-point number) can compare only the number that it has read. It MUST state this limit in its documentation.

This equality is the one used by `enum` and `uniqueItems` only. The numeric comparisons of `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum` and `multipleOf` are not defined here.

---

<a id="sec-7"></a>
## 7. Discriminator

<a id="sec-7-1"></a>
### 7.1 Purpose

The discriminator is the mechanism by which a validator identifies the actual type of an instance when the declared property type is abstract or has subtypes. When the declared type is concrete and has no subtypes, the schema alone determines the type, so the discriminator MAY be omitted on embedded objects of that type ([§7.2](#sec-7-2)). A property whose declared type has subtypes can also allow omission, by declaring the type to assume ([§6.2.1](#sec-6-2-1)).

<a id="sec-7-2"></a>
### 7.2 Discriminator Property

The discriminator is a property whose name matches the schema's `discriminator` value (default `"_type"`). It MUST be present on:

1. the **root instance** of a document, i.e. the instance passed to validation ([§9.1](#sec-9-1));
2. every **top-level object of a graph document**, in `roots` and in `objects`, where it is written as `$type` ([§8.12.3](#sec-8-12-3));
3. every **embedded object** (the value of a type-reference property, or an item of an array of a type reference) whose declared type is **abstract** or **has subtypes**.

It MAY be omitted on an embedded object in two cases:

- the property declares an `assumedType` ([§6.2.1](#sec-6-2-1)): the object is validated as the assumed type;
- the declared type is **concrete and has no subtypes**: the object is validated as the declared type, which is the only type it can have.

A validator MUST NOT infer the type of an object from its other properties: the type comes either from the discriminator or, where the discriminator may be omitted, from the schema as described above.

A type **has subtypes** when it is the supertype (`extends`, [§5.2](#sec-5-2)) of any other type in the schema, counting the types of all its packages. Since a type cannot be extended from another schema, and a loaded schema cannot change ([Appendix B](#appendix-b)), whether a type has subtypes is fixed for a given schema version, whatever else is loaded in the registry.

When the discriminator is present, it is always resolved and checked as in [§7.5](#sec-7-5), including where it could have been omitted: its value MUST be a string naming a concrete type that is the declared type or one of its subtypes.

The discriminator property is implicitly part of every type's effective property set and is string-valued. Validators MUST reject an instance that lacks it where it is required, with `MISSING_DISCRIMINATOR` ([§9.7](#sec-9-7)).

> **Schema evolution**: adding a subtype to a type `T`, in a new version of the schema that declares it, makes the discriminator required on embedded objects declared as `T`. Data that omitted it remains valid against the schema version it was created for, but not against the new version; such a change is therefore breaking and calls for a new schema version. Data migrated to the new version must add the discriminator to those objects.

<a id="sec-7-3"></a>
### 7.3 Discriminator Value

For type `T`, the discriminator value is:
1. The value of `T.discriminatorValue` if present.
2. Otherwise, the key under which `T` is declared in the `types` map.

The package that declares `T` is not part of its discriminator value: a type `Invoice` of package `billing` appears in data as `"_type": "Invoice"`, not `"billing.Invoice"`. Packages organize the schema and do not affect the data.

<a id="sec-7-4"></a>
### 7.4 Uniqueness

Discriminator values MUST be unique across all the types of a schema, in all its packages. A registry loader MUST report a collision as a load error. Two packages MAY declare types with the same name only if their discriminator values differ, which requires `discriminatorValue` on at least one of them.

Uniqueness is not required across the registry. Different schemas, including two versions of the same schema, MAY define types with the same discriminator value and MUST be loadable into the same registry.

<a id="sec-7-5"></a>
### 7.5 Dispatch Algorithm

Given an instance `I`, a target type `T`, and the scope `S` of the schema validated against ([§10.5](#sec-10-5)):

1. Read `I[discriminator]` → value `D`. If absent: when the discriminator may be omitted ([§7.2](#sec-7-2)), let `C` be the assumed type if the property declares one and `T` otherwise, and continue at step 5; otherwise report `MISSING_DISCRIMINATOR` and stop. If not a string, report `INVALID_DISCRIMINATOR_TYPE` and stop.
2. Locate type `C` in `S` where `C.discriminatorValue == D`. If not found, report `UNKNOWN_TYPE`. Types of loaded schemas that are not in `S` MUST NOT be considered.
3. Verify that `C` is not abstract. If `C.abstract == true`, report `ABSTRACT_TYPE`.
4. Verify that `C` is `T` or a subtype of `T` (C appears in the subtree rooted at T in the type hierarchy). If not, report `TYPE_MISMATCH`.
5. Validate `I` against `C`.

The complexity of step 2 is O(1) when the registry indexes the types of each scope by discriminator value (RECOMMENDED).

---

<a id="sec-8"></a>
## 8. Instance Model

<a id="sec-8-1"></a>
### 8.1 Instance

An OOJS instance is a JSON object. JSON arrays, strings, numbers, booleans, and `null` are not valid standalone instances (they may appear as property values).

<a id="sec-8-2"></a>
### 8.2 Discriminator Presence

An instance validated as a named type MUST include the discriminator property where [§7.2](#sec-7-2) requires it (the document root, top-level graph objects, and embedded objects whose declared type is abstract or has subtypes, unless the property declares an `assumedType`), and MAY omit it on other embedded objects. When present, its value MUST be a JSON string.

<a id="sec-8-3"></a>
### 8.3 Property Set

The valid properties of an instance of type C are:
- All properties in the effective property set of C (see [§5.5](#sec-5-5)).
- The discriminator property.

<a id="sec-8-4"></a>
### 8.4 Closed-World Mode (default)

By default, OOJS operates in closed-world mode: a property present in the instance but not in C's effective property set causes a validation failure.

<a id="sec-8-5"></a>
### 8.5 Open-World Mode

A schema MAY declare `"additionalProperties": true` at the schema level (see [§4.1](#sec-4-1)) to enable open-world mode. In open-world mode, properties present in an instance but not declared in the type's effective property set are silently ignored rather than rejected.

The `additionalProperties` field is a schema-level setting; it applies uniformly to all types in the schema and cannot be overridden per type in v1.0. When absent it defaults to `false` (closed-world). The validation algorithm refers to this as `schema.closedWorld`, where `closedWorld` is `true` when `additionalProperties` is `false` (the default) and `false` when `additionalProperties` is `true`.

---

<a id="sec-8-6"></a>
### 8.6 Object Relationships

OOJS types can be associated with one another in ways that go beyond inheritance. A **relationship** is a runtime connection between instances of two types. Relationships are expressed through property definitions ([§6](#sec-6)) and fall along two independent axes:

- **Cardinality**: how many instances of the associated type are involved (has-one or has-many).
- **Structure**: whether the associated instance is embedded inside the owning instance (vertical) or referenced by identifier from a separate location (horizontal).

These axes are orthogonal: any combination of cardinality and structure is valid.

The type hierarchy ([§3.4](#sec-3-4)) describes what a type *is*. Relationships describe what a type *has*. The two concepts are independent: a `Dog` IS-A `Animal` (inheritance); an `Encounter` HAS-MANY `ClinicalEntry` values (relationship).

---

<a id="sec-8-7"></a>
### 8.7 Has-One and Has-Many

**Has-one** — the owning type holds a reference to exactly one instance of the associated type (or a concrete subtype thereof). In OOJS, has-one is expressed as a type reference property ([§6.2](#sec-6-2)) or a string property holding an ID ([§8.9](#sec-8-9)).

**Has-many** — the owning type holds zero or more instances of the associated type. In OOJS, has-many is expressed as an array property ([§6.3](#sec-6-3)) whose `items` is either a type reference (for embedded objects) or a primitive string type (for ID references).

The `minItems` and `maxItems` constraints on an array property ([§6.3](#sec-6-3)) allow a schema author to further restrict cardinality — for example, `"minItems": 1` expresses a "has-one-or-more" constraint, and equal `minItems` and `maxItems` express an exact count.

| Cardinality | OOJS representation |
|-------------|---------------------|
| Has-one (vertical) | TypeRefProperty: `"b": { "type": "B" }` |
| Has-many (vertical) | ArrayProperty with TypeRef items: `"bs": { "type": "array", "items": { "type": "B" } }` |
| Has-one (horizontal) | IdRefProperty: `"b": { "refType": "B" }` |
| Has-many (horizontal) | ArrayProperty with IdRef items: `"bs": { "type": "array", "items": { "refType": "B" } }` |

A plain `{ "type": "string" }` property MAY still be used for horizontal references whose target type is not modelled in the schema (opaque/external IDs). `IdRefProperty` is RECOMMENDED whenever the target type is known.

---

<a id="sec-8-8"></a>
### 8.8 Vertical Relationships (Hierarchical / Embedded)

A **vertical relationship** (also called *hierarchical* or *composition*) embeds the associated object directly inside the owning object's JSON representation. In this relationship, the embedded instance:

- carries its own discriminator property and is fully validated by the OOJS validator as part of its owner's validation;
- exists only within the scope of its owner's JSON document;
- has no independent identity within that document (though it MAY carry an application-level identifier as a plain property).

> **Note — this is a property of the relationship, not the type.** The target type definition is not restricted to vertical use. The same type MAY also appear as the target of a horizontal relationship declared by a different source type ([§8.9](#sec-8-9)). The choice between vertical and horizontal belongs to each individual property declaration, not to the target type itself.

**Has-one vertical** — expressed as a TypeRefProperty ([§6.2](#sec-6-2)):

```json
"Motor": {
  "properties": {
    "horsepower": { "type": "number", "minimum": 1 },
    "cylinders":  { "type": "integer", "minimum": 1 }
  },
  "required": ["horsepower", "cylinders"]
},
"Car": {
  "properties": {
    "make":  { "type": "string" },
    "model": { "type": "string" },
    "motor": { "type": "Motor" }
  },
  "required": ["make", "model", "motor"]
}
```

A valid `Car` instance embeds the `Motor` object directly:

```json
{
  "_type": "Car",
  "make":  "Acme",
  "model": "Roadster",
  "motor": { "_type": "Motor", "horsepower": 220, "cylinders": 4 }
}
```

**Has-many vertical (polymorphic)** — expressed as an ArrayProperty ([§6.3](#sec-6-3)) whose item type is abstract, accepting any concrete subtype:

```json
"Encounter": {
  "properties": {
    "id":       { "type": "string" },
    "findings": {
      "type":  "array",
      "items": { "type": "ClinicalEntry" }
    }
  },
  "required": ["id"]
}
```

A valid `Encounter` instance embeds mixed-type `ClinicalEntry` subtypes inline:

```json
{
  "_type": "Encounter",
  "id":    "enc-001",
  "findings": [
    { "_type": "Observation", "id": "obs-001", "timestamp": "...", "subjectId": "p-1", "code": "8480-6", "value": 120 },
    { "_type": "Diagnosis",   "id": "dx-001",  "timestamp": "...", "subjectId": "p-1", "icdCode": "J18.9", "certainty": "confirmed" }
  ]
}
```

Each item in the array is validated independently by the discriminator dispatch algorithm ([§7.5](#sec-7-5)). This is the primary mechanism for polymorphic collections in OOJS.

**Characteristics of vertical relationships:**

- The validator enforces the full structure of every embedded object automatically.
- The entire object graph is self-contained in one JSON document.
- Embedded objects do not need a globally unique identifier (though they MAY have one).
- Appropriate for **ownership/composition**: when the embedded object's lifecycle is tied to its owner in this specific relationship.
- Not appropriate for a property whose value must be independently shareable across multiple owners — use a horizontal relationship for that property instead.

---

<a id="sec-8-9"></a>
### 8.9 Horizontal Relationships (Non-Hierarchical / Reference by ID)

A **horizontal relationship** (also called *non-hierarchical* or *association by reference*) stores only an opaque identifier that points to an associated object. In this relationship, the associated object is NOT embedded in the JSON; it resides in a separate location (another document, a database row, an API response).

> **Note — this is a property of the relationship, not the type.** The target type definition is not restricted to horizontal use. The same type MAY also appear as the target of a vertical (embedded) relationship declared by a different source type ([§8.8](#sec-8-8)). The choice between horizontal and vertical belongs to each individual property declaration, not to the target type itself.

**Has-one horizontal** — expressed as an `IdRefProperty` ([§6.4](#sec-6-4)):

```json
"Car": {
  "properties": {
    "carId": { "type": "string" },
    "make":  { "type": "string" },
    "model": { "type": "string" },
    "owner": { "refType": "Person" }
  },
  "required": ["carId", "make", "model", "owner"]
}
```

A valid `Car` instance carries the owner's ID string, not the owner's full object:

```json
{
  "_type": "Car",
  "carId": "car-001",
  "make":  "Acme",
  "model": "Roadster",
  "owner": "person-007"
}
```

The property is named `owner` (matching the OO model's `owner: Person` declaration), not `ownerId`. The target type `Person` is explicit in the schema; the validator confirms the value is a string and does not follow the reference. That `person-007` exists, and is a `Person`, is up to the application ([§6.4](#sec-6-4)).

**Has-many horizontal** — expressed as an array with `IdRefProperty` items:

```json
"Fleet": {
  "properties": {
    "fleetId": { "type": "string" },
    "name":    { "type": "string" },
    "cars":    { "type": "array", "items": { "refType": "Car" } },
    "persons": { "type": "array", "items": { "refType": "Person" } }
  },
  "required": ["fleetId", "name"]
}
```

A valid `Fleet` instance holds only IDs; the `Car` and `Person` objects are fetched separately:

```json
{
  "_type":   "Fleet",
  "fleetId": "fleet-001",
  "name":    "City Fleet",
  "cars":    ["car-001", "car-002", "car-003"],
  "persons": ["person-007", "person-008"]
}
```

**Characteristics of horizontal relationships:**

- OOJS validates only the structural type of the ID property (it is a string); referential integrity — whether the referenced object actually exists — is outside the scope of this specification and MUST be enforced by the application layer.
- In this relationship, the associated object is treated as having an independent lifecycle; it can be updated, transferred, or deleted without affecting the owner's JSON document.
- The same object instance can be referenced by multiple owners simultaneously (many-to-many patterns).
- The JSON document remains small even when many objects are associated.
- Appropriate for **associations**: when, in the context of this specific relationship, the referenced object exists independently and may be shared.

> **Important — validation coverage**: Because a horizontal relationship stores only a string ID, the OOJS validator never inspects or validates the structure of the referenced object — it only confirms the ID property is a string. If the same target type is also used in a vertical relationship elsewhere in the schema, those embedded instances ARE fully validated. The same type therefore has different validation coverage depending on which relationship style each source type chooses. This is by design; schema authors should account for it.

> **Note — same-document references**: The referenced objects in a horizontal relationship do not have to reside in a separate document or data store. When it is useful to serialize a complete object graph in one JSON file, the **Graph Document format** ([§8.12](#sec-8-12)) allows referenced objects to be co-located in the same document and linked via `{ "$ref-id": "<id>" }` expressions instead of bare ID strings. This preserves object independence (no embedding) while enabling atomic transport and validation of the whole graph.

---

<a id="sec-8-10"></a>
### 8.10 Choosing Between Vertical and Horizontal

The following guidelines assist schema authors in selecting the appropriate relationship style **for each individual property declaration**. They are advisory, not normative.

These questions are evaluated **per relationship** (i.e., per property on the source type), not as a global classification of the target type. The same target type may give different answers depending on which source type is declaring the relationship and for what purpose.

| Question (evaluate for this specific relationship) | Vertical (embed) | Horizontal (ID ref) |
|----------|-----------------|---------------------|
| In this relationship, does the associated instance have an independent identity? | No → embed | Yes → reference |
| Can the same instance be referenced by multiple owners simultaneously? | No → embed | Yes → reference |
| Must the entire graph be validated in one pass? | Yes → embed | No → reference |
| Is the document size a concern with large collections? | No → embed | Yes → reference |
| Is referential integrity enforced by the schema? | Yes (automatically) | No (application responsibility) |
| Does the associated object outlive its owner in this relationship? | No → embed | Yes → reference |

**Mixing styles freely — including for the same target type.** A single schema may freely mix vertical and horizontal relationships, and the same target type MAY be used in both styles by different source types. For example, a schema might declare:

- `Car` embeds `Motor` vertically — the motor has no existence outside this car instance.
- `ServiceRecord` references `Motor` horizontally by ID — the motor is an independently-existing entity that the service record points to.

Both relationships are valid in the same schema. `Motor` is not locked into one style. Each source type (`Car`, `ServiceRecord`) independently decides how it relates to `Motor` based on the semantics of that particular relationship.

**What MUST NOT be done**: a source type MUST NOT mix vertical and horizontal in the same property. A property is either a TypeRefProperty (vertical) or a string property (horizontal) — not both. The choice is made once, per property, at schema definition time.

---

<a id="sec-8-11"></a>
### 8.11 Unidirectional and Bidirectional Relationships

<a id="sec-8-11-1"></a>
#### 8.11.1 Definitions

A relationship between types A and B has a **direction**: the side that holds the reference is called the **source** and the side being pointed to is called the **target**.

- A **unidirectional relationship** is navigable in one direction only. The source type declares a property that references the target, but the target type declares no corresponding back-reference. Navigation from target back to source requires a separate query or index maintained by the application.

- A **bidirectional relationship** is navigable in both directions. Both types declare properties that reference each other, forming a pair of complementary references. Either side can be used as a starting point to reach the other.

Directionality is a schema design choice, not a constraint enforced by OOJS. The validator treats each property independently; it has no knowledge of whether two properties in different types are intended to form a bidirectional pair.

<a id="sec-8-11-2"></a>
#### 8.11.2 Unidirectional Relationships

In a unidirectional relationship, only one type declares the reference.

**Example — unidirectional horizontal has-one**: `Invoice` references its `Customer` by ID. `Customer` has no knowledge of its invoices.

```json
"Customer": {
  "properties": {
    "customerId": { "type": "string" },
    "name":       { "type": "string" }
  },
  "required": ["customerId", "name"]
},
"Invoice": {
  "properties": {
    "invoiceId":  { "type": "string" },
    "amount":     { "type": "number", "minimum": 0 },
    "customerId": {
      "type":        "string",
      "description": "UNIDIRECTIONAL HAS-ONE HORIZONTAL → Customer. Navigate: Invoice → Customer. No back-reference on Customer."
    }
  },
  "required": ["invoiceId", "amount", "customerId"]
}
```

Instances:

```json
{ "_type": "Customer", "customerId": "cust-1", "name": "Acme Corp" }

{ "_type": "Invoice", "invoiceId": "inv-001", "amount": 450.00, "customerId": "cust-1" }
```

To find all invoices for a given customer the application must query for `Invoice` instances where `customerId` equals the customer's ID. The schema alone does not express this navigation path.

**Characteristics of unidirectional relationships:**

- Simpler schema — only one property to declare and maintain.
- The target type is unaware it is being referenced; it can be updated independently without touching the reference-holder type.
- No consistency to enforce between the two ends — there is only one end.
- Suitable when navigation is needed in only one direction, or when the target type is shared across many schemas (avoiding coupling).

<a id="sec-8-11-3"></a>
#### 8.11.3 Bidirectional Relationships

In a bidirectional relationship, both types declare properties that reference each other. This allows navigation from either end without a secondary lookup.

**Example — bidirectional horizontal has-one / has-many**: `Person` holds a list of car IDs (`carIds`); `Car` holds a single owner ID (`ownerId`). Both sides reference the other.

```json
"Person": {
  "properties": {
    "personId": { "type": "string" },
    "name":     { "type": "string" },
    "carIds": {
      "type":  "array",
      "items": { "type": "string" },
      "description": "BIDIRECTIONAL HAS-MANY HORIZONTAL ↔ Car. This is the inverse side: navigate Person → [Car]."
    }
  },
  "required": ["personId", "name"]
},
"Car": {
  "properties": {
    "carId":   { "type": "string" },
    "make":    { "type": "string" },
    "ownerId": {
      "type":        "string",
      "description": "BIDIRECTIONAL HAS-ONE HORIZONTAL ↔ Person. This is the owning side: navigate Car → Person."
    }
  },
  "required": ["carId", "make", "ownerId"]
}
```

Instances (showing both sides of the same relationship):

```json
{ "_type": "Person", "personId": "person-1", "name": "Alice", "carIds": ["car-1", "car-2"] }

{ "_type": "Car", "carId": "car-1", "make": "Acme", "ownerId": "person-1" }
{ "_type": "Car", "carId": "car-2", "make": "ZipCar", "ownerId": "person-1" }
```

**Consistency in bidirectional relationships** — OOJS validates each instance independently and does not cross-check the two ends of a bidirectional pair. The following inconsistent state passes OOJS validation without error:

```json
{ "_type": "Person", "personId": "person-1", "name": "Alice", "carIds": ["car-1"] }

{ "_type": "Car", "carId": "car-1", "make": "Acme", "ownerId": "person-2" }
```

Here `Person` claims to own `car-1` but `Car` claims its owner is `person-2`. OOJS reports no validation error because each object is individually structurally valid. **Maintaining bidirectional consistency is the application's responsibility.** Schema authors SHOULD document which side is considered authoritative (the *owning side*) when the two ends disagree.

**Owning side convention**: In horizontal bidirectional relationships it is RECOMMENDED to designate one side as the owning side — the side whose property is the authoritative source of truth for the relationship. By convention:

- For has-one / has-many pairs, the "many" side (the one with the foreign key scalar) is typically the owning side (`Car.ownerId` in the example above).
- For many-to-many pairs, either side may be chosen; the choice SHOULD be documented in the schema's `description` fields.

**Example — bidirectional vertical has-many / unidirectional back-reference**: A vertical relationship (embedded array) can carry a back-reference ID on the embedded object to make it navigable in both directions, even though the embedded object cannot literally point to its container.

```json
"Report": {
  "properties": {
    "reportId": { "type": "string" },
    "sections": {
      "type":  "array",
      "items": { "type": "Section" },
      "description": "HAS-MANY VERTICAL (owning side): Sections are embedded in the Report."
    }
  },
  "required": ["reportId", "sections"]
},
"Section": {
  "properties": {
    "sectionId": { "type": "string" },
    "title":     { "type": "string" },
    "reportId": {
      "type":        "string",
      "description": "BACK-REFERENCE (horizontal): the ID of the Report this Section belongs to, stored redundantly to enable navigation from Section → Report without parsing the full Report document."
    }
  },
  "required": ["sectionId", "title", "reportId"]
}
```

A valid `Report` with back-references embedded in each `Section`:

```json
{
  "_type":    "Report",
  "reportId": "rpt-001",
  "sections": [
    { "_type": "Section", "sectionId": "sec-001", "title": "Introduction", "reportId": "rpt-001" },
    { "_type": "Section", "sectionId": "sec-002", "title": "Findings",     "reportId": "rpt-001" }
  ]
}
```

As before, OOJS does not verify that `section.reportId` matches the ID of the enclosing `Report`. That invariant is enforced by the application.

**Characteristics of bidirectional relationships:**

- Navigation is possible from either side without a secondary query.
- Both ends must be kept in sync when the relationship changes — this is an application responsibility.
- One side should be designated the *owning side* to resolve conflicts and guide update logic.
- Not applicable to vertical relationships in their pure form (an embedded object cannot hold a JSON reference to its container object); a back-reference ID on the embedded object approximates bidirectionality for horizontal navigation.

<a id="sec-8-11-4"></a>
#### 8.11.4 Summary Table

| | Unidirectional | Bidirectional |
|---|---|---|
| Properties declared | One side only | Both sides |
| Navigation | Source → Target only | Either direction |
| Consistency to maintain | None (single source of truth) | Application must keep both ends in sync |
| Schema complexity | Lower | Higher |
| Coupling between types | Weaker | Stronger |
| OOJS enforcement | N/A | None — each object is validated independently |
| Applicable to vertical? | Yes (normal case) | Back-reference ID only (not pure embedding) |
| Applicable to horizontal? | Yes | Yes |

---

<a id="sec-8-12"></a>
### 8.12 Graph Document Format

A **graph document** is a single JSON file that contains multiple interconnected OOJS instances. Rather than storing one object per file, a graph document collects a set of objects and their inter-references within one JSON envelope, enabling a complete object graph to be serialized, transported, and validated atomically.

<a id="sec-8-12-1"></a>
#### 8.12.1 Motivation

In horizontal relationships ([§8.9](#sec-8-9)), referenced objects normally reside outside the current JSON document — in a separate file, database row, or API response. However, it is often useful to serialize a complete object graph into one document without embedding every object vertically inside a single root. Vertical embedding ([§8.8](#sec-8-8)) would either duplicate shared objects or force an arbitrary nesting hierarchy. The graph document format avoids both problems:

- Each object retains its independent identity via a `$id` field.
- References between objects use `{ "$ref-id": "<id>" }` — typed and navigable, but not embedded.
- Shared objects are stored exactly once regardless of how many other objects reference them.
- The entire graph can be validated and transmitted as a single unit.

<a id="sec-8-12-2"></a>
#### 8.12.2 Document Structure

A graph document is a JSON object with the following top-level fields:

| Field | Required | Type | Description |
|-------|----------|------|-------------|
| `$oojs` | Yes | string | OOJS version string (e.g. `"1.0"`). The same version as the schema's `$oojs` field ([§4.2](#sec-4-2)); both refer to the OOJS specification version. |
| `$schema` | Yes | string | The `$id` of the schema the graph conforms to ([§8.14](#sec-8-14)). |
| `$version` | Yes | string | The `$version` of that schema ([§8.14](#sec-8-14)). All objects of the graph conform to this one schema version. |
| `roots` | Yes | array | Entry-point objects of the graph. Every object MUST have a `$id` and `$type`. |
| `objects` | No | object | Map of `"$id" → object` for non-root objects. Every object MUST have a `$id` and `$type`. When absent it is treated as empty. |

`$id` values MUST be unique across the entire graph document — including both `roots` and `objects`. A `$ref-id` MAY target any object regardless of whether it appears in `roots` or `objects`.

Example — two employees sharing one department:

```json
{
  "$oojs": "1.0",
  "$schema": "https://example.org/schemas/employees",
  "$version": "1.0.0",
  "roots": [
    {
      "$type": "Employee",
      "$id": "emp-alice",
      "name": "Alice",
      "employeeId": "E-001",
      "department": { "$ref-id": "dept-eng" }
    },
    {
      "$type": "Employee",
      "$id": "emp-bob",
      "name": "Bob",
      "employeeId": "E-002",
      "department": { "$ref-id": "dept-eng" }
    }
  ],
  "objects": {
    "dept-eng": {
      "$type": "Department",
      "$id": "dept-eng",
      "name": "Engineering"
    }
  }
}
```

Both `emp-alice` and `emp-bob` reference the same `dept-eng` object. The Department object is stored once and shared — a pattern that cannot be expressed with pure vertical embedding, which would require duplicating the embedded object in every parent.

<a id="sec-8-12-3"></a>
#### 8.12.3 Object Identity Fields

Every object within a graph document carries two OOJS-reserved metadata fields:

| Field | Description |
|-------|-------------|
| `$type` | The type name of this object, as registered in the schema. **In graph documents the discriminator key is always the literal string `$type`**, regardless of the schema's `discriminator` setting (which applies only to standalone instances). |
| `$id` | Graph-scoped unique identifier for this object; used as the target of `$ref-id` references. |

`$id` values MUST be unique within the graph document. They are opaque string labels; they do not need to match any persistent storage key, but SHOULD correspond to the object's domain identifier when one exists (e.g., a database primary key or a slug).

> **`$id` naming note**: The `$id` field on a graph-document object is a graph-scoped identity label. It is unrelated to the `$id` field on a schema document ([§4.3](#sec-4-3)), which is a schema URI. The two `$id` fields appear in different contexts and are never confused by a processor.

<a id="sec-8-12-4"></a>
#### 8.12.4 References — `$ref-id`

A reference to another object within the same graph document is expressed as a JSON object containing exactly one field:

```json
{ "$ref-id": "dept-eng" }
```

A `$ref-id` expression MAY appear in any property position where a TypeRef (`{ "type": "SomeType" }` in the schema) is expected. The value MUST be the `$id` of an object that appears in either `roots` or `objects` within the same graph document.

Schema definition corresponding to the employee example above:

```json
"Employee": {
  "properties": {
    "employeeId": { "type": "string" },
    "name":       { "type": "string" },
    "department":  { "type": "Department" }
  },
  "required": ["employeeId", "name", "department"]
},
"Department": {
  "properties": {
    "name": { "type": "string" }
  },
  "required": ["name"]
}
```

When validating a graph document, a `{ "$ref-id": "dept-eng" }` value in `Employee.department` is resolved to the `Department` object with `"$id": "dept-eng"` and validated against the `Department` type definition.

<a id="sec-8-12-5"></a>
#### 8.12.5 Validation of Graph Documents

Validation of a graph document first checks the declaration on the graph document root against the schema validated against ([§8.14](#sec-8-14), [§9.2](#sec-9-2) Phase 0); if it is missing or does not match, the graph is not validated further. It then proceeds in two passes:

**Pass 1 — Reference resolution**: Build an index of all objects in `roots` (and `objects` if present) keyed by their `$id`. A `$ref-id` may target any object in `roots` or `objects`. Verify that every `$ref-id` target exists in the index; emit `UNRESOLVED_REFERENCE` ([§9.7](#sec-9-7)) errors for any that do not.

**Pass 2 — Per-object validation**: For each object in `roots` (and `objects` if present), in any order:

1. Read `$type` to determine the type name, then look up the corresponding type definition in the scope of the schema the graph document is validated against ([§10.5](#sec-10-5)). The targets of `$ref-id` expressions are resolved in the same scope. If `$type` is absent or the type is unknown, emit the appropriate error and skip this object.
2. Construct a synthetic standalone instance by copying the object, replacing `$type` with the schema's discriminator key (e.g., `"_type": "Employee"` if the schema's discriminator is `"_type"`), and removing `$id`. This synthetic instance is what the standard validation algorithm ([§9.2](#sec-9-2)) receives.
3. Before invoking [§9.2](#sec-9-2), substitute each `$ref-id` expression in the synthetic instance's properties: look up the target object in the index and type-check it against the property's declared TypeRef type. Do **not** recursively re-validate the target object inline — it will be (or has been) validated independently in this same Pass 2 loop. This approach makes cycle handling implicit: no visited-set tracking is required.
4. Run the standard validation algorithm ([§9.2](#sec-9-2)) on the synthetic instance.
5. Report each error with a JSON Pointer [RFC6901] `path` relative to the root of the **graph document** (not the synthetic instance). A graph document is an ordinary JSON tree: `$ref-id` expressions are data inside it and do not nest one object within another, so every object has exactly one location under the graph root. The pointer for an object is therefore `/roots/<index>` or `/objects/<escaped $id>`, and the path within that object is appended as in [§9.2](#sec-9-2). Because the synthetic instance carries the schema's discriminator key while the graph object carries `$type`, discriminator errors (`UNKNOWN_TYPE`, `ABSTRACT_TYPE`, `TYPE_MISMATCH` on the discriminator) MUST be reported at the object's `$type` member. An error whose location is the object itself (e.g. `MISSING_DISCRIMINATOR`) is reported at the object's pointer.

   For the example in [§8.12.2](#sec-8-12-2):

   | Error location | `path` |
   |---|---|
   | `department` of `emp-alice` (first root) | `/roots/0/department` |
   | `name` of `dept-eng` | `/objects/dept-eng/name` |
   | `$type` of `emp-bob` (second root) | `/roots/1/$type` |
   | `emp-bob` itself | `/roots/1` |

   The object's `$id` is not repeated in the path: for `objects` the member name is the `$id`, and for `roots` it is found at `/roots/<index>/$id`. Every reported path resolves against the graph document as written.

Cross-object consistency (bidirectional pairs, referential completeness) remains the application's responsibility, as it is in standalone-instance validation.

<a id="sec-8-12-6"></a>
#### 8.12.6 Comparison with Other Serialization Styles

| Style | Objects per document | References | Embedding | Shared objects |
|-------|---------------------|------------|-----------|----------------|
| Standalone instances | One | Bare ID strings | No | N/A |
| Vertical (embedded) | One root + owned children | N/A | Yes (deep nesting) | No — duplicated per parent |
| Graph document | Many | `{ "$ref-id": "..." }` | No | Yes — stored once, referenced many times |

Use a graph document when:
- The domain model contains shared objects (many-to-many or fan-out relationships).
- Atomic validation of the whole graph is required.
- Avoiding duplication of embedded objects is important.
- The full graph needs to be transmitted in one payload.

Use standalone instances (with bare ID strings) when:
- Objects are retrieved and validated independently (API pagination, lazy loading).
- The associated objects live in a separate data store.
- Graph completeness at document level is not required.

---

<a id="sec-8-13"></a>
### 8.13 Cycles in the Object Model

A **cycle** (also called a loop or circular reference) occurs when a chain of relationships leads back to a type or object that already appeared in the chain. OOJS explicitly permits cycles at both the schema level and the instance level.

<a id="sec-8-13-1"></a>
#### 8.13.1 Cycles in the Schema (Class Model)

A cycle in the schema arises when the type-reference chain in *property definitions* contains a type that references itself, directly or indirectly:

- **Self-referential**: `Employee.manager` is a TypeRef to `Employee`. An employee can have a manager who is also an employee.
- **Two-type cycle**: `Employee.department` is a TypeRef to `Department`, and `Department.head` is a TypeRef to `Employee`. Each type references the other.
- **N-type cycle**: `A.b` → `B`, `B.c` → `C`, `C.a` → `A`. The chain closes after N hops.

> **Important distinction**: [§3.4](#sec-3-4) prohibits cycles in the *inheritance* (`extends`) chain — a type must not be its own ancestor. That prohibition does not apply to TypeRef properties. TypeRef properties form a directed graph that may contain cycles; the `extends` relation forms a directed forest (no cycles). These two graphs are independent.

These are all valid OOJS schemas. A schema parser processes only the type *names* (strings) when loading type definitions; it never expands a TypeRef recursively during loading. As a result schema loading always terminates regardless of how many cycles the type graph contains.

```json
"Employee": {
  "properties": {
    "employeeId": { "type": "string" },
    "name":       { "type": "string" },
    "manager":    { "type": "Employee" }
  },
  "required": ["employeeId", "name"]
},
"Department": {
  "properties": {
    "departmentId": { "type": "string" },
    "name":         { "type": "string" },
    "head":         { "type": "Employee" }
  },
  "required": ["departmentId", "name"]
}
```

The `Employee ↔ Department` cycle above is perfectly valid. Both types load without error; the TypeRef strings are resolved only at validation time.

<a id="sec-8-13-2"></a>
#### 8.13.2 Cycles in Graph Document Instances

In a graph document ([§8.12](#sec-8-12)), objects are connected by `$ref-id` references. Those references can form cycles in the instance data as well:

```json
{
  "$oojs": "1.0",
  "roots": [
    {
      "$type": "Employee",
      "$id":   "emp-alice",
      "employeeId": "E-001",
      "name":  "Alice",
      "manager": { "$ref-id": "emp-bob" }
    }
  ],
  "objects": {
    "emp-bob": {
      "$type": "Employee",
      "$id":   "emp-bob",
      "employeeId": "E-002",
      "name":  "Bob",
      "manager": { "$ref-id": "emp-alice" }
    }
  }
}
```

Here Alice's manager is Bob and Bob's manager is Alice — a two-node cycle. Longer cycles (A → B → C → A) are equally valid.

OOJS validators MUST handle cycles in graph document instances without entering an infinite loop. Cycle safety is achieved structurally by the validation algorithm ([§8.12.5](#sec-8-12-5) Pass 2): each object in the graph is validated exactly once in the top-level loop, and `$ref-id` expressions are only type-checked against their target's `$type` — the target object is never re-validated inline. Because no recursive traversal of `$ref-id` references occurs during validation, cycles require no visited-set tracking and impose no special handling. Validation terminates in O(N) time where N is the number of objects in the graph, regardless of cycle depth or count.

> **Note**: cycles are only possible in horizontal relationships ([§8.9](#sec-8-9)) and graph documents. Vertical (embedded) relationships cannot form cycles because JSON itself cannot represent a value that contains itself — a JSON value tree is always a DAG.

<a id="sec-8-13-3"></a>
#### 8.13.3 Cycles in Standalone Instances

In standalone instances that use bare ID strings for horizontal references ([§8.9](#sec-8-9)), no object traversal occurs during validation — the validator checks only that the ID property is a string of the correct type. Cycles therefore have no special meaning and require no special handling: each instance is validated independently without following any references.

---

<a id="sec-8-14"></a>
### 8.14 Schema and Version Declaration

A document states the schema and the schema version it conforms to, so that it is only ever validated against the schema version it was created for:

| Member | Type | Value |
|--------|------|-------|
| `$schema` | string | The `$id` of the schema ([§4.3](#sec-4-3)) |
| `$version` | string | The `$version` of that schema ([§4.7](#sec-4-7)) |

Both members are REQUIRED on the **root object of a standalone document**, next to the discriminator:

```json
{
  "$schema": "https://example.org/schemas/pets/1.2.3",
  "$version": "1.2.3",
  "_type": "Owner",
  "name": "Ann",
  "pet": { "name": "Rex" }
}
```

In a **graph document** they are REQUIRED once, on the graph document root next to `$oojs` ([§8.12.2](#sec-8-12-2)), and apply to every object in `roots` and `objects`: a graph cannot mix schema versions.

The declaration is document metadata, not part of any type's property set. It appears only on the document root: on an embedded object, or on a top-level graph object, `$schema` and `$version` are undeclared properties (rejected with `ADDITIONAL_PROPERTY` in closed-world mode). They cannot collide with declared properties, whose names cannot start with `$` ([§11.2](#sec-11-2)).

Validation checks the declaration first, against the schema the document is validated against ([§9.2](#sec-9-2) Phase 0): a missing declaration is reported as `MISSING_SCHEMA` / `MISSING_VERSION`, a different value (including a malformed version) as `SCHEMA_MISMATCH` / `VERSION_MISMATCH`. A document with any of these errors is not validated further, since its contents would be checked against a schema version it does not claim.

JSON Schema has no equivalent: it associates instances with schemas only outside the document, through a `describedby` link or a media type, and has no schema versions ([§1.1](#sec-1-1)).

> **Note**: other instance examples in this document omit the declaration for brevity.

---

<a id="sec-9"></a>
## 9. Validation

<a id="sec-9-1"></a>
### 9.1 Entry Point

`validate(instance I, type T, schema V, registry R) → ValidationResult`

`I` is the root of a document, which declares the schema and version it conforms to ([§8.14](#sec-8-14)). `V` is the schema validated against: the declaration is checked against it, and its scope `S = scope(V, R)` ([§10.5](#sec-10-5)) determines which types exist for the whole validation, including inside values whose types are defined in other packages of `V`.

`T` MUST be a type in `S`. If it is not, the validator MUST report `UNKNOWN_TYPE` and MUST NOT validate the instance as `T`.

A `ValidationResult` is either `valid` or a non-empty list of `ValidationError` objects. Each `ValidationError` has:
- `path`: JSON Pointer [RFC6901] to the offending location in the instance. When validating a graph document, the pointer is relative to the graph document root ([§8.12.5](#sec-8-12-5)).
- `code`: A machine-readable error code (see [§9.7](#sec-9-7)).
- `message`: A human-readable description.
- `params` (optional): An object with machine-readable details specific to the error code, following the convention of common JSON Schema validators. For `MISSING_REQUIRED` it MUST contain `missingProperty`, the name of the absent property. Codes that define no details MAY omit `params` or report it as an empty object.

<a id="sec-9-2"></a>
### 9.2 Validation Algorithm

**Error paths**

Paths in error objects follow JSON Pointer [RFC6901] syntax. The root of the instance is represented by the empty string `""`; it is not `"/"`, which in RFC 6901 refers to a member named `""`. A property `foo` at the root is `"/foo"`, a property `bar` of the object in `foo` is `"/foo/bar"`, and the item at index `0` of an array in `foo` is `"/foo/0"`.

The algorithm below carries the pointer of the object being validated in `path`, which is `""` for the instance passed to [§9.1](#sec-9-1). A child location is formed as `path + "/" + escape(token)`, where `escape` replaces `~` with `~0` and then `/` with `~1` ([RFC6901 §3](https://www.rfc-editor.org/rfc/rfc6901#section-3)); array indices are written in decimal. Because an empty `path` is hard to read in human-readable output, implementations MAY display it as `(root)` when formatting an error (e.g. `(root): [MISSING_DISCRIMINATOR] ...`); the `path` value itself MUST remain `""`.

**Phase 0 — Schema and version declaration** (document root only)

```
# S = the schema validated against; I = the document root (the graph root for a graph document)
if "$schema" not in I:
    error(path="", code=MISSING_SCHEMA)
else if I["$schema"] != S.$id:
    error(path="/$schema", code=SCHEMA_MISMATCH)
if "$version" not in I:
    error(path="", code=MISSING_VERSION)
else if I["$version"] != S.$version:
    error(path="/$version", code=VERSION_MISMATCH)
if any error above:
    stop   # the contents are not validated against a schema version the document does not claim
```

**Phase 1 — Discriminator resolution**

```
# validateInstance(instance I, type T, path, scope S, embedded, assumed)
#   S is the scope of the schema validated against, unchanged by recursion.
#   path = "" and embedded = false at the entry point (the document root);
#   embedded = false for top-level graph-document objects;
#   embedded = true for type-reference values and array items (Phase 4).
#   assumed = the property's assumedType (§6.2.1), or null if it declares none
#   or the object is not embedded.
D = I[schema.discriminator]
if D is absent:
    if assumed is not null:
        C = assumed           # §6.2.1
    else if embedded and T.abstract == false and not hasSubtypes(T, S):
        C = T                 # §7.2: the declared type is the only possible type
    else:
        error(path=path, code=MISSING_DISCRIMINATOR)
else:
    if D is not a string:
        error(path=path + "/" + escape(schema.discriminator), code=INVALID_DISCRIMINATOR_TYPE)
    C = S.lookupByDiscriminatorValue(D)
    if C is null:
        error(path=path + "/" + escape(schema.discriminator), code=UNKNOWN_TYPE, message="unknown type: D")
    if C.abstract == true:
        error(path=path + "/" + escape(schema.discriminator), code=ABSTRACT_TYPE)
    if not isSubtypeOf(C, T):
        error(path=path + "/" + escape(schema.discriminator), code=TYPE_MISMATCH,
              message="C is not a subtype of T")
```

`hasSubtypes(T, S)` is true when some type in `S` has `T` as its supertype ([§7.2](#sec-7-2)).

For a top-level object of a graph document, the discriminator member in the document is `$type`, so these errors are reported at `path + "/$type"` ([§8.12.5](#sec-8-12-5)).

**Phase 2 — Required properties**

```
for name in effectiveRequired(C):
    if name not in I:
        error(path=path, code=MISSING_REQUIRED, params={"missingProperty": name},
              message="missing required property: name")
```

A missing property has no location in the instance, so, as in JSON Schema (where the error's `instanceLocation` is the object being evaluated), `MISSING_REQUIRED` is reported at the **containing object**, and the property name is given in `params.missingProperty`. For example, validating against a type `Owner` that requires `age` and has a property `pet` of a type that requires `name`:

| Instance | `path` | `params` |
|---|---|---|
| `{"_type":"Owner"}` | `""` | `{"missingProperty":"age"}` |
| `{"_type":"Owner","age":1,"pet":{"_type":"Pet"}}` | `"/pet"` | `{"missingProperty":"name"}` |

This keeps every error path resolvable against the instance.

**Phase 3 — Property validation**

```
effectiveProps = effectivePropertySet(C)
for key in I:
    if key == schema.discriminator:
        continue
    if path == "" and key in ("$schema", "$version"):
        continue   # the document root's declaration (§8.14) is not a property
    if key not in effectiveProps:
        if schema.closedWorld:
            error(path=path + "/" + escape(key), code=ADDITIONAL_PROPERTY)
        else:
            continue
    propDef = effectiveProps[key]
    validateProperty(I[key], propDef, path + "/" + escape(key), S)
```

**Phase 4 — Property-level validation (`validateProperty`)**

```
function validateProperty(value V, propertyDefinition P, path, scope S):
    if P is IdRefProperty:          # refType — typed horizontal reference
        if V is not a string:
            error(path, code=TYPE_MISMATCH)
            return
        if P.minLength defined and unicodeLength(V) < P.minLength:
            error(path, code=STRING_TOO_SHORT)
        if P.maxLength defined and unicodeLength(V) > P.maxLength:
            error(path, code=STRING_TOO_LONG)
        if P.pattern defined and not regexMatch(P.pattern, V):
            error(path, code=PATTERN_MISMATCH)
        return   # do NOT follow the reference; do NOT validate the target object

    else if P.type == "array":
        if V is not a JSON array:
            error(path, code=TYPE_MISMATCH)
        if len(V) < P.minItems:
            error(path, code=ARRAY_TOO_SHORT)
        if P.maxItems defined and len(V) > P.maxItems:
            error(path, code=ARRAY_TOO_LONG)
        if P.uniqueItems == true and V contains duplicates:     # equal values: see the equality of JSON values
            error(path, code=ARRAY_DUPLICATE_ITEMS)
        for i, item in V:
            validateProperty(item, P.items, path + "/" + i, S)

    else if P.type in PRIMITIVE_TYPES:
        validatePrimitive(V, P, path)

    else:  # TypeRefProperty — embedded type reference
        if V is not a JSON object:
            error(path, code=TYPE_MISMATCH)
        refType = P.resolvedType   # resolved at load time
        validateInstance(V, refType, path, S, embedded=true,
                         assumed=P.resolvedAssumedType)   # recursive call (Phase 1–4)
```

<a id="sec-9-3"></a>
### 9.3 Primitive Validation (`validatePrimitive`)

All constraint checks in this section correspond directly to the validation keywords adopted from [JSON-SCHEMA] ([§6.1](#sec-6-1) String Constraints, [§6.1.2](#sec-6-1-2) Numeric Constraints). String length is measured in Unicode code points as specified in [JSON-SCHEMA §6.3.2](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.3.2)–6.3.3. The `pattern` keyword uses ECMA-262 [ECMA-262] regular expression syntax, matching the behaviour defined in [JSON-SCHEMA §6.3.3](https://json-schema.org/draft/2020-12/json-schema-validation.html#section-6.3.3).

```
function validatePrimitive(value V, propertyDefinition P, path):
    expectedKind = kindOf(P.type)  # string/integer/number/boolean/null
    if not jsonKindMatches(V, expectedKind):
        error(path, code=TYPE_MISMATCH)
        return  # do not check further constraints on wrong type

    if P.type == "string":
        if P.minLength defined and unicodeLength(V) < P.minLength:
            error(path, code=STRING_TOO_SHORT)
        if P.maxLength defined and unicodeLength(V) > P.maxLength:
            error(path, code=STRING_TOO_LONG)
        if P.pattern defined and not regexMatch(P.pattern, V):
            error(path, code=PATTERN_MISMATCH)
        if P.enum defined and V not in P.enum:
            error(path, code=ENUM_MISMATCH)

    if P.type in ("integer", "number"):
        if P.minimum defined and V < P.minimum:
            error(path, code=BELOW_MINIMUM)
        if P.maximum defined and V > P.maximum:
            error(path, code=ABOVE_MAXIMUM)
        if P.exclusiveMinimum defined and V <= P.exclusiveMinimum:
            error(path, code=BELOW_EXCLUSIVE_MINIMUM)
        if P.exclusiveMaximum defined and V >= P.exclusiveMaximum:
            error(path, code=ABOVE_EXCLUSIVE_MAXIMUM)
        if P.multipleOf defined and V % P.multipleOf != 0:
            error(path, code=NOT_MULTIPLE_OF)
        if P.enum defined and V not in P.enum:
            error(path, code=ENUM_MISMATCH)

    if P.type == "integer":
        if V has fractional part:
            error(path, code=NOT_INTEGER)
```

<a id="sec-9-4"></a>
### 9.4 Subtype Check

`isSubtypeOf(C, T)` is true if and only if:
- `C` equals `T`, or
- `C.supertype` is defined and `isSubtypeOf(C.supertype, T)` is true.

This check is O(depth of hierarchy) and terminates because the hierarchy is acyclic.

<a id="sec-9-5"></a>
### 9.5 Effective Property Set

`effectivePropertySet(T)`:
- If T has no supertype: T.properties
- Else: effectivePropertySet(T.supertype) overridden by T.properties

A subtype can declare a property with the name of an inherited one only when it redefines it ([§6.5](#sec-6-5)); in that case the definition in T.properties replaces the inherited one. All other names are unique along the chain. This constraint is enforced at schema load time; the validator may assume that each name has one definition in the effective property set, and that a redefinition is valid for the inherited definition as well.

<a id="sec-9-6"></a>
### 9.6 Validation Modes

A validator MUST support two modes:

- **Fail-fast**: Return after the first validation error.
- **Full**: Collect all validation errors before returning.

The default mode is RECOMMENDED to be full. Implementations SHOULD allow callers to choose.

<a id="sec-9-7"></a>
### 9.7 Error Codes

| Code | Meaning |
|------|---------|
| `MISSING_DISCRIMINATOR` | Instance has no discriminator property where one is required ([§7.2](#sec-7-2)) |
| `INVALID_DISCRIMINATOR_TYPE` | Discriminator property value is not a string |
| `UNKNOWN_TYPE` | Discriminator value does not match any type in the scope of the schema validated against, or the root type is not in that scope |
| `ABSTRACT_TYPE` | Discriminator value refers to an abstract type |
| `TYPE_MISMATCH` | Value's JSON kind does not match the declared type |
| `MISSING_REQUIRED` | A required property is absent; reported at the containing object, with the name in `params.missingProperty` ([§9.2](#sec-9-2)) |
| `ADDITIONAL_PROPERTY` | An undeclared property is present (closed-world mode) |
| `STRING_TOO_SHORT` | String length is below `minLength` |
| `STRING_TOO_LONG` | String length is above `maxLength` |
| `PATTERN_MISMATCH` | String does not match `pattern` |
| `ENUM_MISMATCH` | Value is not in `enum` list |
| `BELOW_MINIMUM` | Number is below `minimum` |
| `ABOVE_MAXIMUM` | Number is above `maximum` |
| `BELOW_EXCLUSIVE_MINIMUM` | Number is not above `exclusiveMinimum` |
| `ABOVE_EXCLUSIVE_MAXIMUM` | Number is not below `exclusiveMaximum` |
| `NOT_MULTIPLE_OF` | Number is not a multiple of `multipleOf` |
| `NOT_INTEGER` | Number has a fractional part where integer is required |
| `ARRAY_TOO_SHORT` | Array length is below `minItems` |
| `ARRAY_TOO_LONG` | Array length is above `maxItems` |
| `ARRAY_DUPLICATE_ITEMS` | Array contains duplicate items but `uniqueItems` is true |
| `UNRESOLVED_REFERENCE` | A `$ref-id` value in a graph document does not match any `$id` in the same document ([§8.12.5](#sec-8-12-5)) |
| `MISSING_SCHEMA` | The document root has no `$schema` declaration ([§8.14](#sec-8-14)) |
| `SCHEMA_MISMATCH` | The document's `$schema` is not the `$id` of the schema validated against |
| `MISSING_VERSION` | The document root has no `$version` declaration ([§8.14](#sec-8-14)) |
| `VERSION_MISMATCH` | The document's `$version` is not the `$version` of the schema validated against (including a malformed version) |

---

<a id="sec-10"></a>
## 10. Schema Registry and Packages

<a id="sec-10-1"></a>
### 10.1 Registry

A schema registry is a stateful store of schemas indexed by schema `$id` URI. Processors MUST maintain a registry for the lifetime of a validation session.

<a id="sec-10-2"></a>
### 10.2 Loading

A schema is loaded from all its files. Loading MAY start from any file of the schema: its `packages` member gives the others. When loading a schema:

1. Parse all its files. If any file is missing or cannot be parsed, report a load error.
2. Check that the schema metadata is identical in all files, and that each file declares the package name under which it is listed ([§4.4](#sec-4-4)).
3. Validate each file's structure against this specification ([§4](#sec-4), [§5](#sec-5), [§6](#sec-6)).
4. Check `$id` uniqueness in the registry. If already loaded, skip (idempotent) or error (strict mode). See **Note** below. A schema with an already-loaded `$id` but a different `$version` or a different set of packages MUST be reported as a load error in both modes.
5. After all files have been parsed, resolve all `extends` references, `type` references (TypeRefProperty), and `refType` references (IdRefProperty). Report unresolved references, and references to packages that are not imported, as load errors. `assumedType` references are resolved in the same way, and checked against the rules of [§6.2.1](#sec-6-2-1) once the type hierarchy of the whole schema is known.
6. Build the type hierarchy. Detect and report cycles.
7. Check discriminator value uniqueness across the schema ([§7.4](#sec-7-4)).
8. Index types by discriminator value (O(1) lookup).

If any step fails, no part of the schema is added to the registry.

> **Note — $id collision behaviour**: Step 4 allows two strategies. Idempotent mode (skip if already loaded) is the RECOMMENDED default. Strict mode (error on duplicate) is also valid. What MUST NOT happen in either mode is silently replacing an already-registered schema with a different schema that shares its `$id` — this would invalidate previously resolved type references and produce undefined validator behaviour. Implementations SHOULD document which mode they implement.

<a id="sec-10-3"></a>
### 10.3 Order of Files and Circular Imports

The order in which the files of a schema are read MUST NOT affect the result of loading it. References are resolved only after all files have been parsed (step 5), so two packages MAY import each other.

Circular imports do not permit circular inheritance: an `extends` chain that returns to its starting type is a load error, whether or not it crosses packages.

<a id="sec-10-4"></a>
### 10.4 References Between Packages

A property of type `"core.Entity"`, in a file that imports `core`, refers to the type named `Entity` declared by package `core` of the same schema. The package name is used to resolve references in schema files only. It is not part of the type's discriminator value ([§7.3](#sec-7-3)).

<a id="sec-10-5"></a>
### 10.5 Schema Scope and Isolation

A registry MAY hold any number of schemas, including unrelated schemas and several versions of the same schema. They are isolated from each other.

The **scope** of a schema is the set of all the types of all its packages. Only the types in the scope of a schema exist for a validation against it: discriminator resolution ([§7.5](#sec-7-5)), the subtypes of a type ([§7.2](#sec-7-2)), the admissible root types ([§9.1](#sec-9-1)), and graph-document objects ([§8.12.5](#sec-8-12-5)) are all determined within it.

It follows that loading a schema into a registry MUST NOT change the result of validating a document against any other schema.

For example, with these schemas loaded together:

| Schema | Packages | Types |
|---|---|---|
| `shop` 1.0.0 | `core`, `billing` | `core.Entity`, `billing.Invoice extends core.Entity` |
| `shop` 2.0.0 | `core`, `billing` | the same, plus `billing.CreditNote extends core.Entity` |
| `clinic` 1.0.0 | — | `Encounter` |

- A document declaring `shop` 1.0.0 can use `Invoice`. It cannot use `CreditNote` or `Encounter`.
- A document declaring `shop` 2.0.0 can use `Invoice` and `CreditNote`.
- `clinic` cannot reference `Entity`: it belongs to another schema.

The schema that determines the scope is identified by its `$id`. A processor MAY also let callers select it by `title` and `$version` ([§4.7](#sec-4-7)); since that pair is not guaranteed to be unique, a pair matching more than one loaded schema MUST be reported as an error.

How schemas are versioned and unloaded at runtime is specified in [Appendix B](#appendix-b).

---

<a id="sec-11"></a>
## 11. Naming Rules

<a id="sec-11-1"></a>
### 11.1 Type Names

Type names MUST match the regular expression: `[A-Z][A-Za-z0-9_]*`

Examples of valid type names: `Animal`, `Dog`, `ClinicalEntry`, `FHIR_Observation`

<a id="sec-11-2"></a>
### 11.2 Property Names

Property names MUST match the regular expression: `[a-z_][A-Za-z0-9_]*`

Examples of valid property names: `name`, `icdCode`, `_internalRef`, `startTime`

<a id="sec-11-3"></a>
### 11.3 Package Names

Package names MUST match the same regular expression as property names: `[a-z_][A-Za-z0-9_]*`

<a id="sec-11-4"></a>
### 11.4 Reserved Type Names

The following strings MUST NOT be used as type names:

`array`, `string`, `integer`, `number`, `boolean`, `null`

These are reserved primitive type identifiers. Although the type name regex ([§11.1](#sec-11-1)) already requires an uppercase first character and therefore structurally excludes all of these lowercase strings, they are listed here explicitly to document the reserved set and to guard against any future extension that might relax the regex.

<a id="sec-11-5"></a>
### 11.5 Case Sensitivity

All names are case-sensitive. `Animal` and `animal` are different identifiers.

---

<a id="sec-12"></a>
## 12. Conformance

<a id="sec-12-1"></a>
### 12.1 Conformance Levels

This specification defines two conformance levels:

**Conformance Level 1 — Core Validator**

A Core Validator:
- MUST load and parse OOJS schema documents per [§4](#sec-4).
- MUST load schemas split into packages, and resolve `extends`, type references, and imports per [§10](#sec-10).
- MUST validate instances per [§9](#sec-9).
- MUST report all error codes defined in [§9.7](#sec-9-7).
- MUST implement both fail-fast and full validation modes ([§9.6](#sec-9-6)).
- MUST support all primitive types and constraints ([§6.1](#sec-6-1)).
- MUST implement closed-world validation by default ([§8.4](#sec-8-4)).
- MUST support open-world mode (`additionalProperties: true`) per [§8.5](#sec-8-5).
- MUST validate graph documents per [§8.12](#sec-8-12).

**Conformance Level 2 — Compatible Processor**

A Compatible Processor:
- MUST satisfy all requirements of a Core Validator.
- MUST emit equivalent JSON Schema 2020-12 output for any OOJS schema ([§13](#sec-13)).
- The emitted JSON Schema MUST produce identical validation results for all instances that are valid OOJS instances.

<a id="sec-12-2"></a>
### 12.2 Conformance Test Suite

Implementations MUST pass the official OOJS conformance test suite. It is published in the `conformance/` directory of the specification's repository, as language-independent JSON fixtures; `conformance/README.md` describes their format and how to run them. The suite currently covers `assumedType` ([§6.2.1](#sec-6-2-1)), property redefinition ([§6.5](#sec-6-5)), instances of subtypes (`inheritance/`) and equality of values ([§6.6](#sec-6-6)). The fixtures can also be used to test the JSON Schema mapping ([§13.2](#sec-13-2)). The complete suite will include:
- Schema load tests (valid schemas, invalid schemas, error detection)
- Instance validation tests (valid instances, each error code triggered)
- Package loading, import and reference tests
- Inheritance chain tests (depth ≥ 3)

---

<a id="sec-13"></a>
## 13. JSON Schema Compatibility

A Compatible Processor ([§12.1](#sec-12-1) Level 2) produces JSON Schema 2020-12 [JSON-SCHEMA] output according to the following mapping.

JSON Schema has no notion of a schema version or of instance metadata ([§1.1](#sec-1-1)). The mapping therefore expresses the document declaration ([§8.14](#sec-8-14)) as ordinary `const` properties checked at the document root; the rule that the contents are not validated after a declaration mismatch has no JSON Schema equivalent.

<a id="sec-13-1"></a>
### 13.1 Schema Document → JSON Schema Root

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$id": "<oojs.$id>",
  "title": "<oojs.title>",
  "description": "<oojs.description>",
  "$defs": { ... }
}
```

<a id="sec-13-2"></a>
### 13.2 Type Definition → `$defs` Entries

Each type `T` is emitted as **two** `$defs` entries:

- the **body** entry `T$body`, which holds the properties and constraints of `T` and nothing that depends on the instance being of exactly type `T`. Subtypes reference it to inherit from `T`.
- the **instance** entry `T`, which is what property references and the document root use. It applies the body, and adds the checks that only hold for an instance whose own type is `T`: the discriminator and the closed-world check.

`$` cannot occur in a type name ([§11.1](#sec-11-1)), so `T$body` cannot collide with another type. A type of a package is emitted under its qualified name (`<package>.T`).

The split is needed because the checks of the instance entry cannot be inherited. A subtype instance carries the discriminator value of the subtype, not that of its supertype, and a `unevaluatedProperties: false` inside the supertype's entry does not see the properties declared by the subtype. Applying the supertype's *body* to a subtype instance has neither problem.

For each type `T`:

```json
"T$body": {
  "type": "object",
  "title": "<T.title>",
  "description": "<T.description>",
  "properties": {
    <own properties of T>
  },
  "required": [ <own required properties of T> ],   // omit if empty
  "allOf": [ { "$ref": "#/$defs/<T.supertype>$body" } ]   // omit if no supertype
},

"T": {
  "$ref": "#/$defs/T$body",
  "properties": {
    "<discriminator>": { "type": "string", "const": "<T.discriminatorValue>" },
    "$schema":  { "const": "<oojs.$id>" },
    "$version": { "const": "<oojs.$version>" }
  },
  "required": [ "<discriminator>" ],                // see note on the discriminator below
  "unevaluatedProperties": false                   // omit in open-world mode
}
```

Notes:
- Inheritance is expressed only in the body entries: a body references the body of its supertype, never the instance entry. The properties and the required properties of the supertypes therefore apply to a subtype instance through `allOf`, and the effective required set of a type is the union of the `required` arrays of its body and the bodies of its supertypes.
- `unevaluatedProperties: false` is used (not `additionalProperties`) because the properties of an instance are declared by the body and by the bodies of the supertypes, which are applied through `$ref` and `allOf`, and `unevaluatedProperties` takes them all into account. It is on the instance entry only. In open-world mode ([§8.5](#sec-8-5)) it is omitted.
- The discriminator property is emitted as a `const` to enable discriminated-union tooling.
- A redefined property ([§6.5](#sec-6-5)) is emitted in the `properties` of the body of the subtype, and the definition of the supertype stays reachable through `allOf`. Both apply to the same value, which is exact because a redefinition only restricts the inherited definition. The emitted schema validates the same instances, but an invalid value can be reported by both schemas.
- The discriminator is listed in `required` unless `T` is concrete and has no subtypes ([§7.2](#sec-7-2)); for such a type it is optional on embedded objects, and its `const` still checks it when present. Where the instance entry of such a type is used as one alternative of a `oneOf` ([§13.4](#sec-13-4)), the discriminator is required there.
- `$schema` and `$version` are declared on every instance entry (not required) so that a document root carrying them passes `unevaluatedProperties: false`; their `const` values are those of the schema document declaring `T`. JSON Schema validation therefore accepts them on embedded objects too, which OOJS rejects ([§8.14](#sec-8-14)).
- Where `T` is used as the type of the document root, the root reference MUST require the discriminator and the declaration regardless, e.g. `{ "$ref": "#/$defs/T", "required": ["<discriminator>", "$schema", "$version"] }`.

Example. `CodedText` extends `Text`:

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "$defs": {
    "Text$body": {
      "type": "object",
      "properties": { "value": { "type": "string" } },
      "required": [ "value" ]
    },
    "Text": {
      "$ref": "#/$defs/Text$body",
      "properties": {
        "_type": { "type": "string", "const": "Text" },
        "$schema": { "const": "https://example.org/schema" },
        "$version": { "const": "1.0.0" }
      },
      "required": [ "_type" ],
      "unevaluatedProperties": false
    },
    "CodedText$body": {
      "type": "object",
      "properties": { "code": { "type": "string" } },
      "allOf": [ { "$ref": "#/$defs/Text$body" } ]
    },
    "CodedText": {
      "$ref": "#/$defs/CodedText$body",
      "properties": {
        "_type": { "type": "string", "const": "CodedText" },
        "$schema": { "const": "https://example.org/schema" },
        "$version": { "const": "1.0.0" }
      },
      "unevaluatedProperties": false
    }
  },
  "$ref": "#/$defs/CodedText",
  "required": [ "_type", "$schema", "$version" ]
}
```

This schema accepts `{ "$schema": "https://example.org/schema", "$version": "1.0.0", "_type": "CodedText", "value": "a", "code": "1" }`: `value` comes from `Text$body`, `code` from `CodedText$body`, and `_type` matches the `const` of `CodedText`. It rejects the same instance with `"_type": "Text"` (the property `code` is not declared by `Text`) and rejects `{ ..., "_type": "CodedText", "code": "1" }` (`value` is required by `Text$body`).

The conformance fixtures ([§12.2](#sec-12-2), `conformance/inheritance/`) can be run against an emitted schema as well as against a validator: an instance that a fixture expects to be valid MUST be accepted by the emitted JSON Schema, and one that it expects to be invalid MUST be rejected. The error codes and paths of the fixtures have no JSON Schema equivalent and are not compared.

<a id="sec-13-3"></a>
### 13.3 Abstract Types

The instance entry of an abstract type carries a guard, a JSON Schema `if`/`then` pattern that rejects instances whose discriminator equals the abstract type's own value:

```json
"ClinicalEntry": {
  "$ref": "#/$defs/ClinicalEntry$body",
  "if": {
    "properties": { "_type": { "const": "ClinicalEntry" } },
    "required": ["_type"]
  },
  "then": { "not": {} },
  ...
}
```

In this pattern, `"not": {}` always fails (since `{}` always validates to true), causing any instance that claims `_type: "ClinicalEntry"` to be rejected. An `else` branch is not needed — instances that do not match the `if` condition are not affected by the `then`.

The guard is on the instance entry, not on the body entry, so the subtypes, which reference the body, are not affected by it.

Alternatively, processors MAY omit the abstract guard in the generated schema and rely on discriminated-union routing to never route to the abstract type directly. This is semantically equivalent when all subtypes are enumerated.

<a id="sec-13-4"></a>
### 13.4 Polymorphic Type Reference → `oneOf` + `$ref`

A property `"type": "ClinicalEntry"` (where `ClinicalEntry` has concrete subtypes `Observation`, `Diagnosis`, and `Procedure`) becomes:

```json
{
  "oneOf": [
    { "$ref": "#/$defs/Observation", "required": [ "_type" ] },
    { "$ref": "#/$defs/Diagnosis",   "required": [ "_type" ] },
    { "$ref": "#/$defs/Procedure",   "required": [ "_type" ] }
  ]
}
```

Each alternative is the instance entry ([§13.2](#sec-13-2)) of a concrete subtype, and requires the discriminator even when the instance entry does not (a concrete type without subtypes), because the discriminator is what selects the alternative ([§7.2](#sec-7-2)). The `oneOf` list includes all concrete subtypes of `ClinicalEntry` known at generation time (and `ClinicalEntry` itself when it is concrete). A property whose declared type is concrete and has no subtypes is not polymorphic and maps to a plain `{ "$ref": "#/$defs/<T>" }`. The emitted JSON Schema is valid for the closed set of schemas loaded when the Compatible Processor runs; adding new subtypes in a later schema load requires re-generating the JSON Schema output.

A property with `"assumedType": "A"` additionally accepts values without the discriminator; this is the fallback type pattern of JSON Schemas ([Appendix C](#appendix-c)). The emitted schema MUST apply the constraints of `A`, without requiring the discriminator, to such values, and MUST apply the `oneOf` only to values that have it, e.g. with `if`/`then`/`else` on the presence of the discriminator. The `else` branch references the body entry of `A`, and adds `unevaluatedProperties: false` in closed-world mode:

```json
{
  "if": { "type": "object", "required": [ "_type" ] },
  "then": { "oneOf": [ ... ] },
  "else": { "$ref": "#/$defs/A$body", "unevaluatedProperties": false }
}
```

A value whose discriminator is present, including with the value `null`, takes the `then` branch ([§6.2.1](#sec-6-2-1)).

Processors targeting OpenAPI 3.x tooling MAY additionally emit a `discriminator` object as a hint for tooling that supports it:

```json
{
  "oneOf": [ ... ],
  "discriminator": {
    "propertyName": "_type",
    "mapping": {
      "Observation": "#/$defs/Observation",
      "Diagnosis":   "#/$defs/Diagnosis",
      "Procedure":   "#/$defs/Procedure"
    }
  }
}
```

The `discriminator` object is an OpenAPI 3.x extension [OPENAPI] and is not part of JSON Schema 2020-12. Emitting it does not affect the JSON Schema validity of the output document; it is purely advisory for OpenAPI tooling.

<a id="sec-13-5"></a>
### 13.5 Id Reference Property → `{ "type": "string" }`

An `IdRefProperty` (`refType`) maps to a JSON Schema string property. The `refType` target type name has no JSON Schema equivalent — it is OOJS metadata used for type-checking at schema load time and for tooling. String constraints (`minLength`, `maxLength`, `pattern`) are emitted directly.

Example OOJS:
```json
"owner": { "refType": "Person", "minLength": 1 }
```

Emitted JSON Schema:
```json
"owner": { "type": "string", "minLength": 1 }
```

The target type annotation (`Person`) is intentionally dropped in the JSON Schema output because JSON Schema has no concept of typed string references. Tooling that needs the target type MUST consume the OOJS schema directly rather than the derived JSON Schema.

---

<a id="sec-14"></a>
## 14. IANA Considerations

<a id="sec-14-1"></a>
### 14.1 Media Type

This specification proposes the following media type for IANA registration. It has not yet been formally registered.

- Type name: `application`
- Subtype name: `oojs+json`
- Required parameters: none
- Optional parameters: `version` (e.g., `version=1.0`)
- Encoding considerations: Same as `application/json` [RFC8259]
- File extension: `.oojs.json`

---

<a id="sec-15"></a>
## 15. Security Considerations

<a id="sec-15-1"></a>
### 15.1 Recursive Schemas and Cycle Safety

Schemas with recursive type references — where a type directly or indirectly has a property of its own type — are valid and common (e.g., tree structures, self-referential hierarchies).

For **standalone instances** ([§8.1](#sec-8-1)), the JSON value is always a finite tree; there is no mechanism for a JSON value to contain itself. Recursive validation of TypeRef properties therefore always terminates naturally with the depth of nesting in the instance.

For **graph documents** ([§8.12](#sec-8-12)), instance cycles are possible via `$ref-id` references. The validation algorithm in [§8.12.5](#sec-8-12-5) handles cycles safely without any visited-set tracking: each object is validated exactly once in Pass 2, and `$ref-id` targets are type-checked but not recursively re-validated inline. Implementations that deviate from this architecture and instead traverse `$ref-id` references recursively during validation MUST implement cycle detection (a visited set of `$id` values) to avoid infinite loops.

A maximum nesting depth for recursive TypeRef validation SHOULD be configurable in implementations that process standalone instances with deeply nested embedded objects.

<a id="sec-15-2"></a>
### 15.2 Schema Injection

Schema `$id` URIs and package file paths are processed by schema loaders. A loader MUST reject package file paths that leave the schema's directory ([§4.4](#sec-4-4)). Implementations that resolve URIs by fetching remote resources MUST:
- Restrict URI schemes to a configured allowlist (e.g., `https` only).
- Implement timeouts and size limits on remote schema fetches.
- Validate fetched content against this specification before trusting it.

<a id="sec-15-3"></a>
### 15.3 Denial of Service via Large Schemas

An adversarially crafted schema with very deep inheritance chains or very large numbers of subtypes may cause O(N) or O(depth) operations to be expensive. Implementations SHOULD enforce limits on:
- Maximum inheritance depth (RECOMMENDED: 64)
- Maximum number of types per schema (RECOMMENDED: 1024)
- Maximum number of properties per type (RECOMMENDED: 256)

---

## References

### Normative References

- **[RFC2119]** Bradner, S., "Key words for use in RFCs to Indicate Requirement Levels", BCP 14, RFC 2119, March 1997. <https://www.rfc-editor.org/rfc/rfc2119>
- **[RFC3986]** Berners-Lee, T., Fielding, R., and Masinter, L., "Uniform Resource Identifier (URI): Generic Syntax", RFC 3986, January 2005. <https://www.rfc-editor.org/rfc/rfc3986>
- **[RFC6901]** Bryan, P., Ed., Zyp, K., and Nottingham, M., Ed., "JavaScript Object Notation (JSON) Pointer", RFC 6901, April 2013. <https://www.rfc-editor.org/rfc/rfc6901>
- **[RFC8259]** Bray, T., Ed., "The JavaScript Object Notation (JSON) Data Interchange Format", RFC 8259, December 2017. <https://www.rfc-editor.org/rfc/rfc8259>
- **[JSON-SCHEMA]** Wright, A., Andrews, H., Hutton, B., "JSON Schema Validation: A Vocabulary for Structural Validation of JSON", draft-bhutton-json-schema-validation-01, December 2020. <https://json-schema.org/draft/2020-12/json-schema-validation>
- **[SEMVER]** Preston-Werner, T., "Semantic Versioning 2.0.0". <https://semver.org/spec/v2.0.0.html> — referenced for the meaning of `MAJOR.MINOR.PATCH` in `$version` ([§4.7](#sec-4-7)).
- **[ECMA-262]** Ecma International, "ECMAScript Language Specification", ECMA-262, 14th edition, June 2023. <https://tc39.es/ecma262/> — referenced for the regular expression syntax used by the `pattern` keyword ([§6.1.1](#sec-6-1-1), [§9.3](#sec-9-3)).

### Informative References

- **[OPENAPI]** OpenAPI Initiative, "OpenAPI Specification 3.1.0", February 2021. <https://spec.openapis.org/oas/v3.1.0>
- **[XSD]** W3C, "XML Schema Part 1: Structures Second Edition", October 2004. <https://www.w3.org/TR/xmlschema-1/>
- **[AVRO]** Apache Software Foundation, "Apache Avro Specification", 2023. <https://avro.apache.org/docs/current/specification/>

---

## Appendix A — Implementation Guide (Informative)

This appendix collects practical guidance for implementors. Nothing here overrides the normative requirements in [§1](#sec-1)–[§15](#sec-15); it explains the intent behind design choices and flags common pitfalls.

### A.1 `$id` Is an Identifier, Not a Locator

The `$id` URI ([§4.3](#sec-4-3)) uniquely names a schema within a registry. It is an opaque identifier — no conforming processor is required to resolve it over a network or map it to a filesystem path. An implementation that attempts to HTTP-GET a `$id` URI and receives a 404 is not witnessing a spec violation; it is observing that the URI was never intended to be dereferenceable.

**Consequence**: there is no automatic schema discovery in OOJS. The files of a schema are located through its `packages` member, not through its `$id`.

### A.2 Registry Bootstrapping Is the Caller's Responsibility

Because §A.1 defines no automatic resolution, the caller loads each schema it wants to validate against, before calling `validate()`. Since a schema does not reference other schemas, schemas can be loaded in any order. For a schema split into packages, loading any one of its files loads the whole schema ([§10.2](#sec-10-2)).

A processor that loads schemas from a source other than a file system (a database, an archive, memory) SHOULD accept all the files of a schema in one call, in any order.

### A.3 Eager vs Lazy Type Reference Resolution

[§10.2](#sec-10-2) step 5 requires resolving "all `extends` references and type references within `properties`" at load time. This applies equally to:

- `extends` strings in type definitions (supertype links), and
- `type` strings in property definitions that name another type (`TypeRefProperty`).

**Eager resolution** (resolving property type strings to `TypeDef` objects during `loadSchema()`) is strongly RECOMMENDED because:

- Broken references (typos, missing imports) are detected immediately when the schema is loaded, not silently until a particular code path is exercised during validation.
- The validator can use the pre-resolved `TypeDef` pointer directly, making validation simpler and faster.

**Lazy resolution** (resolving property type strings at validation time) is not prohibited by the normative text, but it defers error detection in a way that makes broken schemas hard to diagnose in production. Implementations that choose lazy resolution SHOULD clearly document this behaviour.

The reference implementation follows eager resolution: after building the type hierarchy, a second pass iterates every property in every type and resolves `TypeRefProperty` strings to `TypeDef` pointers. A load error is reported if any reference cannot be resolved.

### A.4 The Silent $id Replacement Hazard

An implementation that allows a second schema with the same `$id` to overwrite the first one in the registry creates a subtle correctness hazard: any `TypeDef` objects that were resolved against the first schema (via `extends` or `TypeRefProperty` resolution) now point to types in a schema that is no longer registered, while newly resolved references point to the replacement. The registry is in an internally inconsistent state.

To avoid this, implementations MUST choose one of:

- **Idempotent (RECOMMENDED)**: return the already-registered schema unchanged; ignore the new document entirely.
- **Strict**: report a load error if a schema with the same `$id` is loaded again.

Neither strategy allows silent replacement.

### A.5 Discriminator Values and Packages

The package of a type is not part of its discriminator value ([§7.3](#sec-7-3)). This keeps data independent of how the schema is organized: moving a type to another package does not invalidate existing documents. When two packages need types with the same name, the schema author sets `discriminatorValue` on one of them.

---

<a id="appendix-b"></a>
## Appendix B — Implementation Rules (Normative)

The rest of this specification defines what a schema is and when a document is valid against it. This appendix defines how a processor manages schemas at runtime.

<a id="sec-b-1"></a>
### B.1 A Schema Is One Unit

A schema describes one object model and has a single `$id` and a single `$version`. It MAY be split into packages, one file per package ([§4.4](#sec-4-4)). The files of a schema are parts of that one schema: they are not schemas of their own, and they all carry the same schema metadata.

<a id="sec-b-2"></a>
### B.2 A Schema Is Loaded All at Once

A processor MUST load a schema, with all its files, into the registry in a single operation. If any part fails to load, no part of the schema is loaded.

Types or files MUST NOT be added to a schema after it has been loaded.

<a id="sec-b-3"></a>
### B.3 A Loaded Schema Does Not Change

Loading another schema MUST NOT add to, remove from, or otherwise change the types of a schema already in the registry. In particular, a type cannot be extended from outside its schema ([§5.2](#sec-5-2)): a type and all its subtypes are declared in the same schema and loaded together.

Extending or otherwise changing an existing schema produces a new version of it, with a new `$version` ([§4.7](#sec-4-7)) and a new `$id` ([§4.3](#sec-4-3)). The new version is a complete schema, loaded like any other.

<a id="sec-b-4"></a>
### B.4 Versions Coexist

Several versions of the same schema MAY be loaded in the registry at the same time. Each is an independent schema.

Data created for a version of a schema MUST be validated against that version and only that version, as declared by the document's `$schema` and `$version` ([§8.14](#sec-8-14)). A processor MUST NOT validate it against another version, including a newer one, and MUST NOT fall back to another version when the declared one is not loaded.

<a id="sec-b-5"></a>
### B.5 Unloading

A processor MUST provide a way to unload a schema from the registry. Unloading removes the whole schema, with all its files.

Unloading a schema that is not loaded does nothing, and the processor SHOULD tell the caller that there was nothing to unload. Unloading does not affect any other loaded schema, since schemas do not depend on each other ([§10.5](#sec-10-5)). After a schema is unloaded, the same `$id` MAY be loaded again, with any `$version` and packages, as a new schema.

A processor that validates concurrently with unloading MUST let a validation that has started complete against the schema it was given, and MUST NOT let a validation that starts after the unload find the schema.

An application that wants to use a new version of a schema, and only that version, unloads the previous version. An application that needs to keep validating data created for both versions keeps both loaded.

---

<a id="appendix-c"></a>
## Appendix C — Migrating from JSON Schema (Informative)

<a id="sec-c-1"></a>
### C.1 The fallback type rule and `assumedType`

JSON Schemas that describe polymorphic data often use a **fallback type**: an attribute accepts values of several types, selected by a discriminator member such as `_type`, and a value that has no discriminator is validated as one of those types. `assumedType` ([§6.2.1](#sec-6-2-1)) is the OOJS equivalent. It exists so that producers do not have to write the discriminator on values that are, nearly always, of one type.

The example is the `name` attribute of the openEHR Reference Model: a `DV_TEXT` or its subtype `DV_CODED_TEXT`, where almost all values are plain `DV_TEXT`.

**JSON Schema** (draft-07; the keywords are the same in 2020-12). The first part restricts the discriminator values, each `if` dispatches on one value, and the last `if` is the fallback:

```json
"COMPOSITION": {
  "type": "object",
  "properties": {
    "name": {
      "allOf": [
        { "properties": { "_type": { "type": "string", "enum": ["DV_TEXT", "DV_CODED_TEXT"] } } },
        { "if":   { "properties": { "_type": { "const": "DV_TEXT" } }, "required": ["_type"] },
          "then": { "$ref": "#/definitions/DV_TEXT" } },
        { "if":   { "properties": { "_type": { "const": "DV_CODED_TEXT" } }, "required": ["_type"] },
          "then": { "$ref": "#/definitions/DV_CODED_TEXT" } },
        { "if":   { "not": { "required": ["_type"] } },
          "then": { "$ref": "#/definitions/DV_TEXT" } }
      ]
    }
  }
}
```

**OOJS**. The subtype relation is declared once, with `extends`, and `assumedType` replaces the three `if`s and the `enum`:

```json
"DV_TEXT": {
  "properties": { "value": { "type": "string" } },
  "required": ["value"]
},
"DV_CODED_TEXT": {
  "extends": "DV_TEXT",
  "properties": { "defining_code": { "type": "string" } },
  "required": ["defining_code"]
},
"LOCATABLE": {
  "abstract": true,
  "properties": { "name": { "type": "DV_TEXT", "assumedType": "DV_TEXT" } }
},
"COMPOSITION": { "extends": "LOCATABLE" }
```

The fallback branch corresponds to `assumedType`, and the other parts to what OOJS does for every type reference: `type` and `extends` give the allowed types, and the discriminator selects among them ([§7.5](#sec-7-5)).

| JSON Schema | OOJS |
|---|---|
| `enum` of the allowed `_type` values | the declared `type` and its subtypes |
| `if` / `then` for each allowed value | dispatch on the discriminator |
| `if: { not: { required: ["_type"] } }`, `then: { $ref: X }` | `"assumedType": "X"` |
| repeated in every attribute that uses it | declared on the property; inherited with it |

The same values on both sides. `name` is the value validated, in an instance of `COMPOSITION` in both cases:

| `name` | JSON Schema | OOJS |
|---|---|---|
| `{ "value": "a" }` | valid, as `DV_TEXT` | valid, as `DV_TEXT` |
| `{ "_type": "DV_TEXT", "value": "a" }` | valid | valid |
| `{ "_type": "DV_CODED_TEXT", "value": "a", "defining_code": "x" }` | valid, as `DV_CODED_TEXT` | valid, as `DV_CODED_TEXT` |
| `{ "value": "a", "defining_code": "x" }` (a coded text that lost its `_type`) | `additionalProperties` error: validated as `DV_TEXT` | `ADDITIONAL_PROPERTY` at `/name/defining_code`: validated as `DV_TEXT` |
| `{ "_type": "DV_DATE", "value": "a" }` | `enum` error at `name._type` | `TYPE_MISMATCH` at `/name/_type` (`UNKNOWN_TYPE` if the schema has no type `DV_DATE`) |
| `{ "_type": "DV_CODED_TEXT", "value": "a" }` | `required` error: `defining_code` | `MISSING_REQUIRED`, `defining_code` at `/name` |
| `{}` | `required` error: `value` | `MISSING_REQUIRED`, `value` at `/name` |

The OOJS results are checked by the conformance tests (`conformance/assumed-type/migration-example.json`). In both languages the value without discriminator is validated as the fallback or assumed type and nothing else. A value of another type that omits the discriminator is not detected as such, only as a value that does not fit the assumed type (fourth row), or, in open-world mode, accepted with the extra members ignored.

<a id="sec-c-2"></a>
### C.2 Differences to know when migrating

1. **Declared once.** In JSON Schema the fallback is written in every attribute. In OOJS it is part of the property, and it is inherited, so it can be written on the supertype that declares the attribute, as `LOCATABLE.name` above, and applies to all its subtypes. Properties that are identical in all the subtypes of a type can be moved to it; that is how the openEHR RM JSON Schema, which has 55 `DV_TEXT` attributes with the fallback, needs only 14 `assumedType` declarations in OOJS.
2. **No fallback means the discriminator is required.** OOJS reports `MISSING_DISCRIMINATOR` for a value without discriminator wherever there is no `assumedType` (and the declared type has subtypes). In JSON Schema, a polymorphic attribute without a fallback branch accepts such a value **without validating it**: no `if` applies, so nothing is checked. A schema can be stricter than it looks to its authors after migration; data that passed only because it was not validated now fails.
3. **The `required` inside the `if`.** In the JSON Schema above, `"required": ["_type"]` in each dispatching `if` is essential: without it, a value without `_type` makes every `if` true, and the value must then satisfy all the types at once. This does not exist in OOJS, where dispatch is not a list of conditions.
4. **A fallback to the only allowed type is not needed.** If the JSON Schema allows a single type for the attribute, with or without the fallback, the OOJS property needs no `assumedType`: the discriminator can already be omitted where the declared type has no subtypes ([§7.2](#sec-7-2)). `assumedType` on such a property is a load error.
5. **The fallback type is checked.** In JSON Schema the fallback can name any type, including one that the `enum` does not allow. In OOJS `assumedType` must be concrete, and be the declared type or one of its subtypes, or the schema is rejected when it is loaded.
6. **Errors.** JSON Schema validators report errors from the branches that were tried, in a form that depends on the validator. OOJS validates the value as exactly one type and reports only its errors, with the codes of [§9.7](#sec-9-7) and a JSON Pointer path.

<a id="sec-c-3"></a>
### C.3 Steps

For each attribute of the JSON Schema that dispatches on a discriminator:

1. Find the types it allows (the `enum`, or the `if`s). The OOJS `type` of the property is the common supertype of those types, which may be one of them or an abstract type that groups them.
2. If there is a fallback branch (`if` with `not` / `required`, `then` with a `$ref`), set `assumedType` to the type of that `$ref`. If the allowed set has a single type, skip this step.
3. If there is no fallback branch, add nothing: the discriminator is required, see point 2 of [C.2](#sec-c-2).
4. Where several attributes of the same type declare the same `type` and `assumedType`, declare the property once on their common supertype.

Going the other way, a Compatible Processor ([§13](#sec-13)) emits the fallback branch for each property that declares `assumedType` ([§13.4](#sec-13-4)).

---

<a id="appendix-d"></a>
## Appendix D — Future Work (Informative)

Ideas that are not part of version 1.0, kept here so they are not lost. None of them is required of an implementation.

<a id="sec-d-1"></a>
### D.1 Partial Property Redefinition

In version 1.0 a redefinition is complete ([§6.5](#sec-6-5)): it restates every restricting keyword of the definition it replaces. A **partial** redefinition would state only what changes, and the other keywords would come from the inherited definition. For authors this is shorter and removes the risk of restating a keyword wrongly.

The processor would build the complete definition when the schema is loaded: take the effective definition of the nearest supertype that has the property, apply the keywords of the redefinition, and check the result against the inherited definition with the rules of [§6.5](#sec-6-5). Validation would then use the complete definition, as it does for a complete redefinition, so it would not cost more at validation time. What is needed is the merge rules per keyword, how a keyword is removed, and whether the type of the property can change in a partial definition. The choice between complete and partial is a trade-off between authoring effort and load-time work, not between correct and incorrect schemas.

<a id="sec-d-2"></a>
### D.2 Renaming a Property in a Subtype

UML allows a redefining property to have a different name (`/pounds {redefines weight}`). In JSON the name is the key of the value, so a renamed property is a different key and a reader of the supertype cannot find the value. It would need a form of `redefines` that names the inherited property, and rules for the instance format.

<a id="sec-d-3"></a>
### D.3 Removing a Property in a Subtype

UML allows a redefinition with multiplicity 0..0. A subtype that removes an inherited property breaks substitutability, since a value valid for the subtype has no such property. It would need a way to state it, and a decision on how that fits the substitutability rule of [§6.5](#sec-6-5).

<a id="sec-d-4"></a>
### D.4 Redefining a Top Type as a Primitive

A model whose top type is declared as a type of the schema ([§6.5](#sec-6-5)) can redefine a property of that type with another type of the model, but not with a primitive (for example a property of type `Any` redefined as `number`), since primitives are not types of the hierarchy. Supporting it needs a way to relate a primitive to a type of the model.
