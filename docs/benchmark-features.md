# Benchmark: JSON Schema and OOJS, feature by feature

This page summarizes a benchmark of 15 small cases, each with a JSON Schema and an OOJS schema describing the same data,
validated against the same documents with Java implementations on both sides: networknt json-schema-validator 2.0.8,
everit 1.14.4 and Justify 3.1.0 for JSON Schema (draft-07), and the OOJS Java implementation. Before any time was measured,
all validators gave the expected result on every document. It complements the
[openEHR case study](benchmark-openehr-rm.md), which measures one real schema.

The method, the cases, the coverage matrix of both languages and the complete results (all validators and schemas, the
machine state of the run) are in [`benchmark/`](../benchmark/README.md) and [`benchmark/results.md`](../benchmark/results.md).

## Results

Of 30 comparisons (valid and invalid documents of 15 cases), OOJS validated faster than the fastest JSON Schema
validator in 26 and slower in 4. Ratios are against the fastest of the three validators and, for polymorphism, the faster
of the `oneOf` and `if`/`then` schemas.

| Case | OOJS vs the fastest JSON Schema, valid / invalid documents | Size of the OOJS schema, minified, against the JSON Schema |
|---|---|---|
| Primitives, string and number constraints | 1.1x to 1.8x faster | 112% to 114% |
| Arrays of primitives | 1.1x slower / 1.3x faster | 113% |
| Embedded documents, arrays of documents, nesting, large arrays | 1.3x to 2.1x faster | 84% to 93% |
| Inheritance, 3 levels | 1.9x slower / 1.4x slower | 155% |
| Polymorphism, 3 subtypes | 1.7x / 2.7x faster | 74% |
| Polymorphism, 5 / 20 / 50 subtypes | 3.1x / 9.3x / 22.7x faster, and 3.3x / 8.3x / 17.9x faster | 67% / 56% / 54% |
| Value with an omitted type (`assumedType`) | 3.0x / 3.7x faster | 67% |
| References by id | 2.2x slower / 1.4x faster | 150% |

- **Polymorphism is where the difference is largest.** The time of OOJS for the invalid documents does not change with the
  number of subtypes (4.3 to 4.6 µs from 3 to 50), while JSON Schema takes longer with more subtypes in both forms: with
  `if`/`then`/`else`, networknt takes 12.5 µs with 3 subtypes and 77.8 µs with 50; with `oneOf`, 26.1 and 329 µs.
- **Plain structures: OOJS is faster by a smaller factor**, 1.1x to 2.1x.
- **Where OOJS is slower:** inheritance, valid documents of the id-reference case, and the valid documents of the
  arrays of primitives. The code of the Java implementation rebuilds the inherited properties of a type at each call and
  serializes each item of a `uniqueItems` array to compare it; this has not been profiled.
- **Schema size:** the OOJS schema is smaller for polymorphism and `assumedType` and larger, by 12% to 55%, for the simple
  cases and inheritance, because OOJS declares each type and level that JSON Schema flattens or leaves out.
- **Features without an equivalent** in the other language, such as `const`, `anyOf`, `not` and tuples (JSON Schema only)
  or `extends`, `assumedType` and references by id (OOJS only), are listed in the
  [coverage matrix](../benchmark/README.md#coverage-json-schema-draft-07-and-oojs-10).

## What this does not show

- One machine, one JVM, one run (2 forks x 5 iterations); margins up to 24% on some results.
- Times are for small sets of documents, in microseconds; only large arrays reach hundreds of microseconds.
- Draft-07 only, and only the Java implementations: other languages and drafts may differ.
- Parsing and schema loading are not measured here.
- The OOJS documents have three more properties at the root (`_type`, `$schema`, `$version`), the metadata the OOJS
  specification requires; the benchmark adds them and the validation of the rest of the document is the same.
