# Issue #14: Java test coverage gaps (review notes)

**Status:** for review. **Date:** 2026-12-15.
**Applies to:** branch `14_optional_discriminator` (PR #18), not yet merged into `master`. The tests listed under each gap's "Fix applied" were added in commit `f4092e9` on that branch. The behaviours in [Gap 5](#gap-5-declared-type-from-an-imported-schema) and [Gap 6](#gap-6-registryhassubtypes-tested-only-indirectly) were checked by running the validator on that commit.

## Background: the rule under test

An **embedded object** (the value of a type-reference property, or an item of an array of a type reference) MAY omit the discriminator when its declared type is **concrete and has no subtypes**. It is then validated as the declared type. The discriminator stays **required** on:

- the document root;
- every top-level graph object (`roots` and `objects`, written `$type`);
- embedded objects whose declared type is **abstract** or **has subtypes**.

When present, the discriminator is always resolved and checked against the declared type. A type "has subtypes" when it is the supertype of any other type.

The first version of `OptionalDiscriminatorTest` (15 cases) covered the core of the rule: omission on attributes and array items, validation as the declared type, a present discriminator (matching, another type, unknown, non-string), required on concrete types with subtypes and on abstract attributes, the document root, a subtype declared in another file, and graph documents. The six gaps below were missing.

## Summary

| # | Gap | Possible bug left undetected | Status on the branch | Open question |
|---|-----|------------------------------|----------------------|---------------|
| 1 | Array items of an abstract type | Abstract items accepted without discriminator | Test added | — |
| 2 | Present discriminator naming an abstract type, where it could be omitted | Abstract type accepted when the discriminator is optional | Test added | — |
| 3 | Open-world mode | Omission behaving differently when undeclared properties are allowed | Test added | — |
| 4 | Nesting | Rule applied only at the first level of embedding | 3 tests added | — |
| 5 | Declared type from an imported schema | Wrong discriminator name or value used for imported types | Test added | **Yes**: discriminator name per schema, and discriminator value format (spec §7.3 vs Java) |
| 6 | `Registry.hasSubtypes()` tested only indirectly | Wrong answer or stale cache | Test added | **Yes**: where subtypes are counted (whole registry vs. "the schema") |

The test schema used in the examples (`OptionalDiscriminatorTest.schemaMap()`):

```json
{
  "$oojs": "1.0", "$version": "1.0.0", "$id": "https://example.org/schemas/optdisc",
  "types": {
    "Wrapper":   { "properties": { "code": { "type": "Code" }, "text": { "type": "Text" } } },
    "Code":      { "properties": { "value": { "type": "string" } }, "required": ["value"] },
    "Text":      { "properties": { "value": { "type": "string" } } },
    "CodedText": { "extends": "Text", "properties": { "code": { "type": "Code" } } },
    "Base":      { "abstract": true },
    "Leaf":      { "extends": "Base" },
    "Entry": {
      "properties": {
        "code":    { "type": "Code" },
        "text":    { "type": "Text" },
        "base":    { "type": "Base" },
        "wrapper": { "type": "Wrapper" },
        "codes":   { "type": "array", "items": { "type": "Code" } },
        "texts":   { "type": "array", "items": { "type": "Text" } },
        "bases":   { "type": "array", "items": { "type": "Base" } }
      }
    }
  }
}
```

- **Concrete, no subtypes** (discriminator optional when embedded): `Code`, `Wrapper`, `CodedText`, `Leaf`, `Entry`.
- **Concrete, with subtypes:** `Text` (extended by `CodedText`).
- **Abstract:** `Base`.

The instance examples below omit the document's `$schema`/`$version` declaration for brevity; the tests add it.

---

## Gap 1: array items of an abstract type

**What was missing.** The abstract case was tested only for a single-valued attribute (`base`). Array items reach the rule through a different path in the validator (`validateArray` → `validateProperty` → `validateTypeRef`).

**Why it matters.** A regression in how array items are dispatched could accept an abstract-typed item without a discriminator. The validator would then have no concrete type to validate it as.

**Example.**

```json
{ "_type": "Entry", "bases": [ { "_type": "Leaf" }, {} ] }
```

Expected: `MISSING_DISCRIMINATOR` at `/bases/1`. The first item is valid.

**Fix applied.** `array_items_of_abstract_type_require_discriminator`.

**Alternative fixes.**
- **Matrix test.** Generate one case per combination of *position* × *declared type kind*: position is attribute, array item or nested attribute; declared type kind is concrete without subtypes, concrete with subtypes, or abstract. Each combination has an expected outcome for "discriminator absent". This covers every combination by construction instead of case by case, and would have made gaps 1 and 4 impossible to miss.
- **Property-based test** (e.g. jqwik) that generates random schemas and instances and compares the validator against a simple reference implementation of the rule. This catches more, but costs more to set up for a single rule.

---

## Gap 2: present discriminator naming an abstract type, where it could be omitted

**What was missing.** Where the discriminator is optional, a present discriminator was tested as matching, as another type (`TYPE_MISMATCH`), as unknown (`UNKNOWN_TYPE`) and as a non-string (`INVALID_DISCRIMINATOR_TYPE`), but not as naming an abstract type.

**Why it matters.** "Optional" must not mean "unchecked": the rule says a present discriminator is always resolved. A shortcut such as "if optional, skip the abstract check" would go unnoticed.

**Example.** `code` is declared as `Code`, which is concrete with no subtypes:

```json
{ "_type": "Entry", "code": { "_type": "Base", "value": "a" } }
```

Expected: `ABSTRACT_TYPE` at `/code/_type`. The abstract check comes before the subtype check, so this is not reported as `TYPE_MISMATCH`.

**Fix applied.** `present_abstract_discriminator_is_abstract_type`.

**Alternative fixes.**
- **Table-driven test** of every present-discriminator outcome (valid, non-string, unknown, abstract, not a subtype) for each declared type kind, the same table for optional and required positions. This shows explicitly that the presence check does not depend on whether the discriminator could have been omitted.
- **Reuse `DiscriminatorTest`**, which already covers these outcomes at the document root, by running its cases also at an embedded optional position. Less new code, but it mixes two concerns in one test class.

---

## Gap 3: open-world mode

**What was missing.** Omission was tested only in closed-world mode (the default), where an object without a discriminator but with undeclared properties gets `ADDITIONAL_PROPERTY`.

**Why it matters.**
- In open-world mode undeclared properties are ignored. The test confirms that omission still works there and that the object is still validated as the declared type (its declared properties are still checked).
- It also documents why the rule has to exclude types with subtypes. The original proposal in issue #14 (omission allowed for any concrete type) would, in open-world mode, accept a subtype instance without a discriminator as its base type and silently ignore the subtype's properties.

**Example.** The same schema with `"additionalProperties": true`:

```json
{ "_type": "Entry", "code": { "value": "a", "extra": 1 } }
```

This is valid: `extra` is ignored. With `"value": 1` instead, the result is `TYPE_MISMATCH` at `/code/value`, because the object is still validated as `Code`.

**Fix applied.** `omitted_discriminator_open_world_ignores_undeclared_properties`.

**Alternative fixes.**
- **Run the whole test class in both modes**, for example with a JUnit `@Nested` class per mode, or parameterizing the schema factory with `closedWorld`. Expected results differ only where undeclared properties appear. This is more thorough, but every expectation then needs a per-mode variant.
- **Leave open-world to `AdditionalPropertiesTest`** and add a single omission case there. That keeps world-mode tests together, but splits the #14 tests across two classes.

---

## Gap 4: nesting

**What was missing.** Every case had a single level of embedding (`Entry` → `code`). Nothing showed that the rule applies again at each level. The validator applies it in `validateTypeRef`, which is reached recursively.

**Why it matters.** An implementation that decides once at the first level, for example by passing the flag down instead of recomputing it for each declared type, would pass all the earlier tests. It would be wrong both ways: it would wrongly require the discriminator deeper down, or wrongly allow it to be omitted where a nested declared type has subtypes.

**Examples.** `Wrapper` is concrete with no subtypes; inside it, `code` is a `Code` (no subtypes) and `text` is a `Text` (has a subtype):

```json
{ "_type": "Entry", "wrapper": { "code": { "value": "a" } } }
```

Valid: both levels omit it.

```json
{ "_type": "Entry", "wrapper": { "code": { "value": 1 } } }
```

`TYPE_MISMATCH` at `/wrapper/code/value`: the nested object is validated as `Code`.

```json
{ "_type": "Entry", "wrapper": { "text": { "value": "a" } } }
```

`MISSING_DISCRIMINATOR` at `/wrapper/text`: the outer object may omit it, but the inner one may not.

**Fix applied.** `nested_objects_may_all_omit_discriminator`, `nested_object_without_discriminator_is_validated_as_declared_type`, `nested_object_of_type_with_subtypes_still_requires_discriminator`.

**Alternative fixes.**
- **The matrix test from Gap 1**, with "nested attribute" and "nested array item" as positions.
- **A deeper recursive fixture** (e.g. a self-referencing concrete type `Node { next: Node }`). Note, though, that a self-referencing type has no subtypes only until one is added, and that cycles are only possible in graph documents. A fixed depth of two or three levels is enough to show the rule is evaluated per level.

---

## Gap 5: declared type from an imported schema

**What was missing.** Every declared type was in the same schema document as the referencing type. Two things differ for an imported type:

- the validator validates the embedded object under the **imported schema**, including its discriminator name (`refSchema.discriminator` in `validateTypeRef`);
- the type's discriminator value comes from the imported schema.

**Fix applied.** `imported_concrete_type_without_subtypes_may_omit_discriminator`. With `lib` (discriminator `"kind"`, concrete `Unit` without subtypes) imported by `app` (discriminator `_type`, `Measure.unit: lib.Unit`):

- `{"_type":"Measure","unit":{"symbol":"kg"}}` is valid;
- `{"_type":"Measure","unit":{}}` gives `MISSING_REQUIRED` at `/unit` (validated as `lib.Unit`);
- when present, the discriminator is resolved under `kind`: an unknown value gives `UNKNOWN_TYPE` at `/unit/kind`.

**Behaviour found while writing the test.** Checked on the branch:

| `unit` value | Result |
|---|---|
| `{"symbol":"kg"}` | valid (discriminator omitted) |
| `{"kind":"Unit","symbol":"kg"}` | valid |
| `{"kind":"lib.Unit","symbol":"kg"}` | `UNKNOWN_TYPE` at `/unit/kind` |
| `{"_type":"Unit","symbol":"kg"}` | `ADDITIONAL_PROPERTY` at `/unit/_type` |
| `{"_type":"lib.Unit","symbol":"kg"}` | `ADDITIONAL_PROPERTY` at `/unit/_type` |

These raise two questions. Neither was introduced by #14; #14 makes them more visible because imported embedded objects can now omit the discriminator.

### 5a. One document, several discriminator names

A document validated against `app` uses `_type` at the root and `kind` inside `unit`. A producer that writes `_type` everywhere, which is natural since the document "belongs" to `app`, gets `ADDITIONAL_PROPERTY`. The spec defines the discriminator per schema (§4.5) but does not say which name applies to an embedded object of an imported type.

**Options.**
- **A. Per declaring schema (current Java behaviour).** Each object uses the discriminator of the schema that declares its type. Consistent with "the discriminator is a schema setting", but documents mix keys and producers must know where each type comes from.
- **B. Per document.** The root schema's discriminator applies to the whole document; imported types are recognised under that name. Documents use one key, but the same type is written differently depending on which schema the document belongs to.
- **C. One name per schema set.** All documents that make up one schema (and its imports) must use the same discriminator name, and loading reports an error otherwise. Avoids the question entirely; the cost is that schemas with different settings cannot be combined.

Whichever is chosen, the spec should state it (in §4.5 and §7.2) and Java should test it. The current test pins option A.

### 5b. Discriminator value of an imported type: spec §7.3 vs Java

Spec §7.3: *"For types imported from another schema, the discriminator value defaults to `"<alias>.<TypeName>"`."* Java uses the bare type name (`Unit`); `lib.Unit` is `UNKNOWN_TYPE`. The existing test avoids depending on either by reading the value from `getEffectiveDiscriminatorValue()`.

A likely reason for Java's behaviour: the alias belongs to the *importing* schema (`app` calls it `lib`; another schema could call it `units`), so an alias-qualified value is not a property of the type. The registry, however, indexes types by one global value and requires uniqueness across the registry (§7.4).

**Options.**
- **A. Change the spec to match Java.** The default value is the type name in its declaring schema (or its `discriminatorValue`), whatever alias importers use. Uniqueness across the registry (§7.4) already prevents clashes, and a schema can set `discriminatorValue` to resolve one. This is the simplest option and stable across importers.
- **B. Change Java to match the spec.** Resolve alias-qualified values relative to the root schema's imports. The same object would then need a different value in documents of different importing schemas, and the global index would need a per-schema lookup.
- **C. Qualify by schema identity instead of alias** (e.g. a value derived from the declaring schema's `$id`). Unique and stable, but verbose for producers.

This is a spec/implementation discrepancy outside #14. It may deserve its own issue.

**Alternative fixes for the test gap itself.**
- Keep the test reading the value from the API, as now, until 5b is decided, then pin the expected literal.
- Add the import case to the matrix from Gap 1 as a further dimension (declared type local or imported).

---

## Gap 6: `Registry.hasSubtypes()` tested only indirectly

**What was missing.** `hasSubtypes()` decides the whole rule, but it was exercised only through validation results. Its lazily built cache (reset when a type is registered or a supertype resolved) was exercised by one test, which loaded a second document after a first validation.

**Fix applied.** `registry_has_subtypes`:
- checks true/false for every type of the test schema: `Text` and `Base` true; `Code`, `CodedText`, `Leaf` and `Entry` false;
- loads another document that declares `SpecialCode extends o.Code` and checks that `Code` then has subtypes, i.e. that the cache is recomputed.

**Behaviour found while writing the test: where subtypes are counted.** `hasSubtypes()` looks at every type in the registry. Checked on the branch: with `lib` and `app` loaded as in Gap 5, `{"_type":"Measure","unit":{"symbol":"kg"}}` is valid. Then a third, unrelated schema is loaded into the same registry:

```json
{ "$oojs": "1.0", "$version": "1.0.0", "$id": "https://example.org/other",
  "imports": { "lib": "https://example.org/lib" },
  "types": { "Currency": { "extends": "lib.Unit" } } }
```

After that, the same `app` document fails with `MISSING_DISCRIMINATOR` (`kind`) at `/unit`, although `app` neither imports nor knows about `other`.

The spec text added in #14 (§7.2) says a type has subtypes "when it is the supertype (`extends`) of any other type in the schema, counting every document the schema consists of (all schema documents loaded together in the registry)". In review, "the schema" was described as the set of declarations of one schema across its files, like openEHR RM 1.0.2 being one schema in several files. The registry can hold more than one schema, so "everything in the registry" and "the schema" can differ, as above.

**Options.**
- **A. Whole registry (current).** Simple, and cheap with the cache. Results depend on what else the caller loaded, which can make documents invalid for reasons outside their schema. This is acceptable only if the spec requires one schema (set) per registry.
- **B. Import closure of the schema validated against.** Count subtypes among the types of the root document's schema and everything it imports, transitively. Unaffected by unrelated schemas. However, a subtype declared in a document that imports the base, but is not imported back by it, would no longer count. Today's test `subtype_in_another_file_makes_discriminator_required` (validating against `base` while `ext` extends it) would change outcome. For openEHR, whose RM files import each other, the closure covers the whole RM.
- **C. Explicit schema set.** Add a construct listing the documents that make up one schema (a manifest or "package" with its own `$id` and `$version`), and count subtypes within the set. This matches "one schema, several files" exactly, and fits the new versioning: the set would be what gets a version, and data could declare the set's `$schema`. It is a larger spec change.
- **D. Operational rule only.** Keep A, and state in §10 that a registry used for validation SHOULD contain exactly one schema set. No code change, but correctness then depends on how callers use the registry.

If B or C is chosen, the cache must be keyed by the scope (root schema or set) instead of being global.

**Alternative fixes for the test gap itself.**
- Unit tests in a dedicated `RegistryTest` instead of `OptionalDiscriminatorTest`, which keeps registry behaviour separate from validation behaviour.
- A test that fails on purpose with the current registry-wide behaviour, marked as documenting the open question. This should not be done by disabling or skipping a test; it is better to decide the scope and then pin the expected behaviour.

---

## Not testable in Java

- **Spec and conceptual model text.** These need review, not tests.
- **§13 JSON Schema mapping** (discriminator not in `required` for concrete types without subtypes, still required at the document root, plain `$ref` instead of `oneOf`). The Java implementation has no JSON Schema generator. Options:
  - add a generator and test it against the mapping;
  - add hand-written JSON Schema fixtures for the example schemas and validate the example instances with an off-the-shelf JSON Schema validator (e.g. Ajv, or `jsonschema` in Python) as a conformance check.

## Decisions requested

1. **Gap 5a:** which discriminator name applies to embedded objects of imported types (A per declaring schema / B per document / C one name per set).
2. **Gap 5b:** whether to change the spec's default discriminator value for imported types to match Java (A), or Java to match the spec (B or C). Possibly a separate issue.
3. **Gap 6:** where subtypes are counted (A whole registry / B import closure / C explicit schema set / D operational rule), and whether the spec wording in §7.2 should be adjusted accordingly.
4. Whether to refactor the #14 tests into the position × declared-type-kind matrix suggested in Gap 1.
