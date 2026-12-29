# Phase 2: Conceptual Model

## 1. Overview

This document defines the core concepts of OOJS using an informal but precise vocabulary. These concepts form the semantic foundation for the language design (Phase 3) and the formal specification (Phase 4).

---

## 2. Core Concepts

### 2.1 Schema

A **Schema** is the top-level container. It declares a namespace of named types and provides schema-level metadata. A schema has:

- A unique identifier (`$id`) — a URI; its technical identity. Each released version has its own `$id`
- A **version** (`$version`) — `MAJOR.MINOR.PATCH` following Semantic Versioning; a released version is immutable
- An optional human-readable `title` (the schema's name) and `description`. The name together with the version (e.g. "openEHR Data Types 1.0.2") is the schema's semantic identity for people
- A set of **Type Definitions**
- Optionally, a split into **packages**, one file each. A package imports the other packages whose types it references; a schema never references another schema
- The **discriminator** property name used by its instances (default `_type`, see §2.8.1)
- A **world mode**: closed (default; undeclared properties are rejected) or open (undeclared properties are ignored), set by `additionalProperties`

### 2.2 Type

A **Type** is a named, structured definition. Types are the primary modeling unit, analogous to a *class* in OOP. A type has:

- A **name** — unique within its schema namespace
- An optional **supertype** — at most one declared type (single inheritance)
- A set of **Property Definitions**
- A set of **required** property names (may include inherited properties)
- An **abstract** flag — if true, no instance may directly claim this type
- An optional **discriminator value** — the value instances use to name this type (defaults to the type name)
- Optional metadata: `title`, `description`

Types form a **type hierarchy**: a directed acyclic graph (in practice a forest of trees, since only single inheritance is supported in v1.0).

### 2.3 Property

A **Property** belongs to a type and describes a named slot on instances of that type. A property has:

- A **name** — unique within the type's own property set (inherited properties occupy the same namespace)
- A **value type** — one of:
  - A **primitive type** (see §2.4)
  - A **named type reference** (reference to another type in scope; the value is an embedded object)
  - An **id reference** (`refType`): a string identifier of an instance of a named type stored elsewhere; the referenced object is not validated
  - An **array** of a value type
- Whether it is **required**, which is recorded in the owning type's `required` list rather than on the property
- Optional constraints (specific to primitive types — see §2.4)
- Optional metadata: `title`, `description`

**Property inheritance rule:** A type inherits all properties defined on its supertype (and recursively on the supertype's supertype). A subtype may not re-declare a property with the same name as an inherited property by accident. It can replace one only by declaring it with `"redefines": true`, and the replacement can only restrict the inherited definition (a subtype of the type, tighter constraints, optional made required).

### 2.4 Primitive Types

OOJS defines the following primitive types, aligned with JSON's native types:

| Primitive | JSON representation | Constraints |
|-----------|--------------------|---------------------------------|
| `string`  | JSON string | `minLength`, `maxLength`, `pattern`, `enum`, `format` |
| `integer` | JSON number (integer) | `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf`, `enum` |
| `number`  | JSON number | same as integer |
| `boolean` | JSON boolean | — |
| `null`    | JSON null | — |

### 2.5 Array Type

An **Array** is an ordered, homogeneous collection of items of a single value type. Arrays may be:
- `minItems` / `maxItems` constrained
- Optionally `uniqueItems`

### 2.6 Type Reference

A **Type Reference** points to a named type within the package or an imported package of the same schema. References are resolved at schema load time. Circular references are allowed for graph modeling but must not create infinite instantiation requirements.

### 2.7 Inheritance

OOJS supports **single inheritance**: a type may declare exactly one supertype. The semantics follow standard OOP:

- A subtype *is-a* supertype (Liskov substitution holds)
- All properties of the supertype are available on instances of the subtype
- The required set of a subtype is the union of the supertype's required set and its own
- A type may inherit transitively through a chain of supertypes

**No diamond inheritance.** Since each type has at most one supertype, ambiguity from multiple inheritance cannot arise.

### 2.8 Polymorphism

OOJS supports **subtype polymorphism**: a property declared with type `T` accepts instances of `T` or any concrete descendant of `T`.

Validators must determine the actual type of an instance to apply the correct property constraints. This requires a **discriminator**.

#### 2.8.1 Discriminator

A **discriminator** is a reserved property on an instance that carries the name of the instance's actual type. Each schema sets the discriminator property name (default: `_type`); each type may set the value that names it (`discriminatorValue`).

Rules:
- The discriminator property is implicitly part of every type's property set, and its value is always a string
- Its value is the type's discriminator value: the type name by default (without the package name), unless the type declares its own `discriminatorValue`. Values are unique within the schema
- Validators use the discriminator value to select the appropriate type definition for validation; when present, it must name a concrete type that is the declared type or one of its descendants
- The discriminator is **required** on:
  - the root instance of a document
  - every top-level object of a graph document (see §3.1)
  - every embedded object whose declared type is abstract or has subtypes, unless the property declares an `assumedType`
- The discriminator **may be omitted** on an embedded object whose declared type is concrete and has no subtypes: the schema alone determines its type, so the object is validated as the declared type. It may also be omitted where the property declares an `assumedType`, which is then the type of the object. An object's type is never inferred from its other properties.

A type **has subtypes** when it is the supertype of any other type in the schema (counting all the documents the schema consists of). Adding a subtype is therefore a breaking change: embedded objects of that type must then carry the discriminator.

#### 2.8.2 Abstract vs Concrete Types

- **Abstract type**: may not be directly instantiated; the discriminator value may never equal the name of an abstract type
- **Concrete type**: may be instantiated; where the discriminator is present it names one of the concrete types in scope

---

## 3. Instance Model

An **instance** is a JSON value that is claimed to conform to a named type. The root of a document also declares the schema and version it conforms to (`$schema` and `$version`, see §3.2); the document is only validated against that schema version. An instance is valid with respect to a type `T` if and only if:

1. The instance is a JSON object
2. Its actual type `C` is a concrete type where `C = T` or `C` is a descendant of `T`. `C` is given by the discriminator; where the discriminator may be omitted (§2.8.1) and is absent, `C = T`
3. All required properties of `C` (including inherited ones) are present in the instance
4. All present properties conform to their declared value types and constraints
5. No property is present that is not declared on `C` or any of its supertypes (closed-world assumption, configurable)

### 3.1 Graph Documents

A **graph document** is a single JSON document holding several interconnected instances. Its objects are listed in `objects`, a map of id to object; each carries its type in the discriminator property, its key is its graph-scoped identifier, and they reference each other with `{ "$ref-id": "<id>" }` instead of embedding. Shared objects are therefore stored once, and cycles between objects are allowed. Every top-level object is validated independently against the type named by its discriminator; a `$ref-id` is checked against the target's type but the target is not re-validated inline. The graph declares its schema and version once, on the graph root; all its objects conform to that one schema version.

### 3.2 Schema and Version Declaration

JSON Schema has no metadata in the data: a document does not say which schema, or which version of it, it conforms to. OOJS formalizes that layer so that data is never checked against a schema version it was not created for:

- every document root declares `$schema` (the schema's `$id`) and `$version` (the schema's version); in a graph document they are declared once on the graph root
- validation checks the declaration first; a missing or different declaration is an error, and the contents are then not validated
- data created for a version stays valid against that version; migrating it to a new version means updating it to the new version's rules and re-declaring `$schema` and `$version`

---

## 4. Concept Relationships

```
Schema
  ├── id: URI                             (technical identity, one per version)
  ├── version: MAJOR.MINOR.PATCH
  ├── discriminator: string               (default "_type")
  ├── closedWorld: boolean                (default true)
  ├── metadata: Metadata?
  ├── packages: Package*                  (each imports others of the same schema)
  └── types: TypeDefinition+

TypeDefinition
  ├── name: string
  ├── abstract: boolean
  ├── discriminatorValue: string?         (default: name)
  ├── supertype: TypeDefinition?          (0..1)
  ├── properties: PropertyDefinition*
  ├── required: string*                   (property names)
  └── metadata: Metadata?

PropertyDefinition
  ├── name: string
  ├── valueType: PrimitiveType | TypeReference | IdReference | ArrayType
  └── metadata: Metadata?

IdReference
  ├── targetType: TypeDefinition
  └── constraints: Constraints?           (minLength, maxLength, pattern)

ArrayType
  ├── itemType: PrimitiveType | TypeReference | IdReference
  ├── minItems: integer?
  ├── maxItems: integer?
  └── uniqueItems: boolean?

TypeReference
  ├── typeName: string
  └── assumedType: TypeDefinition?        (type of a value without discriminator)

PrimitiveType
  ├── kind: string | integer | number | boolean | null
  └── constraints: Constraints?
```

---

## 5. Design Decisions

| Decision | Rationale |
|----------|-----------|
| Single inheritance only | Avoids ambiguity; sufficient for most OO domain models; matches most language semantics |
| Discriminator where the type is not fixed by the schema | Required on document roots, top-level graph objects, and embedded objects whose declared type is abstract or has subtypes, so polymorphic dispatch is always explicit and never inferred; optional on embedded objects of concrete types without subtypes, where the schema already fixes the type |
| Redefinition only restricts, no free overriding | A subtype replaces an inherited property only with `"redefines": true` and a narrower definition, so every instance of a subtype stays valid for its supertype (spec §6.5) |
| Closed-world by default | Stricter validation catches modeling errors earlier; open-world mode opt-in |
| No multiple roots | Each type hierarchy is a tree; simpler tooling and reasoning |
| JSON format for schemas | Consistent with JSON Schema; no new parser required; tooling reuse |
| Versioned schemas, declared by data | Each schema version has its own `$id` and an immutable `MAJOR.MINOR.PATCH` version; documents declare the `$schema` and `$version` they conform to, which JSON Schema lacks, so data is never validated against the wrong schema version |
