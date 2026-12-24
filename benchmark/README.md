# Feature-by-feature benchmark: JSON Schema and OOJS in Java

This benchmark compares JSON Schema and OOJS one feature at a time: the same small data model written as a JSON Schema
and as an OOJS schema, and the same documents validated against both, with Java implementations on both sides.
It answers two questions: *what* does OOJS cover compared with JSON Schema, and *how long* does validation take, case by
case, including the cases where JSON Schema is as fast or faster.

It is separate from the [openEHR case study](../docs/benchmark-openehr-rm.md), which measures one large real schema.

Results are in [results.md](results.md). The environment of the run is recorded there.

## What is compared

| | JSON Schema | OOJS |
|---|---|---|
| Language version | draft-07 | 1.0 |
| Validators | networknt json-schema-validator 2.0.8 and 3.0.9, everit-org json-schema 1.14.6, Justify 3.1.0 | the Java implementation of this repository (`java/`), built from the checked out commit |

Why these three: they are the Java validators that read draft-07 and are the most used among those that do (GitHub stars on
2026-12-17: networknt 1,093, everit 898, Justify 102). One more popular library is not included:
`java-json-tools/json-schema-validator` (1,636 stars, last change in 2024) validates draft-04 only, and the cases use
draft-06 and draft-07 keywords (`const`, numeric `exclusiveMinimum`, `if`/`then`/`else`), so it would need different schemas and
the comparison would no longer be of the same schema. Others (json-sKema, jsonschemafriend, vertx-json-schema, medeia-validator)
are not measured yet.

Versions: networknt is measured in the last release of 2.x (Java 8, Jackson 2) and of 3.x (Java 17, Jackson 3). The two use
the same Java package, so each is a separate build (`-Pnn=`). everit 1.14.6 is the last version; its project is in
maintenance mode and names [json-sKema](https://github.com/erosb/json-sKema) as its successor.

All validators run on the same JVM in the same JMH run. JSON Schema draft-07 is used because all three validators support
it (Justify supports up to draft-07); networknt also supports newer drafts, which this benchmark does not use.

### The cases

Each directory in [`cases/`](cases) is one case: `case.json` (title and what it covers), `json-schema.json`, `oojs.json`,
`valid.json` (documents that must be accepted) and `invalid.json` (documents that must be rejected, each with the node
where the error is). The cases are written by `tools/gen_cases.py`; the files are committed so they can be read.

| Case | Covers |
|---|---|
| 01-primitives | string, integer, number, boolean, required properties, closed world |
| 02-string-constraints | minLength, maxLength, pattern, enum |
| 03-number-constraints | minimum, maximum, exclusiveMinimum, exclusiveMaximum, multipleOf, enum |
| 04-arrays-of-primitives | items, minItems, maxItems, uniqueItems, constraints on the items |
| 05-embedded-documents | has-one embedded objects, optional objects, nested required properties |
| 06-arrays-of-documents | has-many embedded objects, errors inside items |
| 07-nesting-depth | a recursive type, documents of 5, 10, 20 and 40 levels |
| 08-large-arrays | arrays of 100 and 1,000 documents |
| 09-inheritance | three levels of `extends`, inherited properties and required, abstract types |
| 10-polymorphism | abstract supertype with a discriminator, 3 subtypes |
| 11-polymorphism-N-subtypes | the same with 5, 20 and 50 subtypes |
| 12-assumed-type | a value whose discriminator may be omitted (`assumedType`) |
| 13-id-references | `refType` (a string in JSON Schema) |
| 14-unique-KIND | `uniqueItems` on integers, decimals, mixed numbers and objects; not part of the average |

### Rules, so the comparison is fair

1. **Both schemas describe the same data.** The same valid documents are accepted and the same invalid documents are
   rejected, with an error on the same node. `compare` checks this for every case, schema and validator; run it before the timing, and do not use
   timings of a run in which it reports a difference (see "Running").
2. **Same documents.** The only difference in the data is that the root of an OOJS document names its type (`_type`)
   and declares its schema and version (`$schema`, `$version`), which OOJS requires (spec §8.2, §8.14) and JSON Schema has
   no equivalent for. The benchmark adds these three properties to the root of each parsed document for OOJS.
3. **Idiomatic JSON Schema.** Closed objects use `additionalProperties: false`; inheritance is flattened (draft-07 has no
   `unevaluatedProperties`, so an `allOf` of closed schemas does not work); polymorphism is written in the two forms that are
   used in practice, `oneOf` over the subtypes (`json-schema.json`), and a chain of `if`/`then`/`else` on the discriminator
   (`json-schema.ifthen.json`). The report shows both and compares OOJS with the fastest.
4. **Parsing and schema loading are not in the time.** Documents are parsed into each validator's own representation
   before the measurement; the time is validation only. Schema loading is measured separately in the openEHR case study.
5. **Everything is reported**, including the cases where JSON Schema is equal or faster, and the cases where the OOJS
   schema is larger.

### What is not covered

- Only the Java implementations. Timings are different in other languages and are not compared here.
- Only draft-07 for JSON Schema. Draft 2019-09 and 2020-12 are not measured.
- Valid and invalid documents are measured as sets of a few documents of different sizes per case, so the times are for the
  set, not for a document. The same set is used for all validators.
- Format validation (`format`) is not compared: in OOJS `format` is informational (§6.1.1), and the JSON Schema validators
  differ in whether they check it.
- Features that exist on one side only are in the coverage matrix and are not timed.

## Coverage: JSON Schema (draft-07) and OOJS 1.0

"Yes" = a keyword or rule with the same meaning. The OOJS column follows the specification of this repository.

| Feature | JSON Schema | OOJS | Notes |
|---|---|---|---|
| `string`, `integer`, `number`, `boolean`, `null` | yes | yes | |
| `minLength`, `maxLength`, `pattern`, `enum` on strings | yes | yes | |
| `format` | yes | informational | not checked by OOJS |
| `minimum`, `maximum`, `exclusiveMinimum`, `exclusiveMaximum`, `multipleOf` | yes | yes | |
| `enum` on numbers | yes | yes | |
| `const` | yes | no | a one-value `enum`; the discriminator is OOJS's own mechanism |
| `required` | yes | yes | |
| `additionalProperties: false` | per schema | per schema (closed world, default) | OOJS has an open-world mode for the whole schema (§8.5) |
| `additionalProperties` as a schema, `patternProperties`, `propertyNames` | yes | no | |
| `minProperties`, `maxProperties`, `dependencies` | yes | no | |
| Arrays: `items` as one schema, `minItems`, `maxItems`, `uniqueItems` | yes | yes | |
| Arrays: tuples (`items` as a list), `additionalItems`, `contains` | yes | no | OOJS arrays are homogeneous (§3.2) |
| Arrays of arrays | yes | no | not in OOJS 1.0 (§6.3) |
| Embedded objects, arrays of objects, recursion (`$ref`) | yes | yes (type references) | |
| Inheritance | `allOf` (closed objects need flattening in draft-07) | `extends` | |
| Abstract types | `if`/`then` with `not: {}` | `abstract` | |
| Polymorphism with a discriminator | `oneOf`, or `if`/`then`/`else` | `discriminator` and `extends`; a type reference accepts the subtypes | |
| Value whose type may be omitted | `if`/`then` fallback on a missing `_type` | `assumedType` | see Appendix C of the specification |
| `allOf`, `anyOf`, `oneOf`, `not`, `if`/`then`/`else` as general composition | yes | no | OOJS has no general composition; `extends` and the discriminator replace it |
| References by id (`refType`) and graph documents | no (an id is a string) | yes | |
| Packages, imports, schema version in the document | `$id`/`$ref` to other files | yes | |
| Annotations | `title`, `description`, `default`, `examples`, `readOnly`, ... | `title`, `description` | |

## Running

Needs JDK 17 and an Internet connection for the dependencies (Maven Central). From this directory:

```
python3 tools/gen_cases.py                  # only to regenerate the cases
tools/run.sh                                # everything: compare and timing with networknt 2.0.8 and 3.0.9, report
tools/run.sh 1 1 2                          # the same, one fork: a quick check, not for results
../java/gradlew -p runner -q compare -Pnn=3.0.9   # only the check of the results, with one networknt version
```

The report is written to `build/report.md`. Keep the machine idle during the timing.

The OOJS implementation is included from `../java` (a Gradle composite build), so the benchmark measures the checked out
code. `-Pargs="1 1 2 05"` runs one fork and only the cases whose name starts with `05`, for a quick check.
