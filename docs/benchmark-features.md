# Benchmark: JSON Schema and OOJS, feature by feature

This page summarizes a benchmark of small cases, each with a JSON Schema and an OOJS schema describing the same data,
validated against the same documents with Java implementations on both sides: networknt json-schema-validator 2.0.8 and
3.0.9, everit 1.14.6 and Justify 3.1.0 for JSON Schema (draft-07), and the OOJS Java implementation (commit `39dc104`,
2026-12-22). Before any time was measured, all validators gave the expected result on every document. It complements the
[openEHR case study](benchmark-openehr-rm.md), which measures one real schema.

The method, the cases, the coverage matrix of both languages and the complete results (all validators and schemas, the
machine state of the run) are in [`benchmark/`](../benchmark/README.md) and [`benchmark/results.md`](../benchmark/results.md).

## One validator for all the cases

Time relative to networknt 2.0.8, geometric mean of 15 cases, each validator with its faster schema form (lower is faster).

| Validator | Valid documents | Invalid documents | All |
|---|---:|---:|---:|
| **OOJS** | **0.24** | **0.30** | **0.27** |
| networknt 2.0.8 | 1.00 | 1.00 | 1.00 |
| networknt 3.0.9 | 1.22 | 1.18 | 1.20 |
| everit 1.14.6 | 0.77 | 2.88 | 1.49 |
| Justify 3.1.0 | 1.90 | 1.87 | 1.88 |

- **networknt 2.0.8 is the JSON Schema validator to compare with.** 3.0.9 is close on plain structures and takes 1.3 to
  1.9 times as long with polymorphism.
- **everit is faster than networknt when documents are valid,** and much slower when they are not. Its project is in
  maintenance mode.

## Against the fastest validator of each case

OOJS validated faster in all 30 comparisons (valid and invalid documents of 15 cases).

| Case | OOJS vs the fastest JSON Schema, valid / invalid documents | Size of the OOJS schema, minified, against the JSON Schema |
|---|---|---|
| Primitives, string and number constraints | 1.2x to 1.9x faster | 112% to 114% |
| Arrays of primitives | 1.1x / 2.2x faster | 113% |
| Embedded documents, arrays of documents, nesting, large arrays | 1.8x to 3.0x faster | 84% to 93% |
| Inheritance, 3 levels | 1.2x / 1.5x faster | 155% |
| Polymorphism, 3 subtypes | 4.5x / 4.3x faster | 74% |
| Polymorphism, 5 / 20 / 50 subtypes | 9x / 26x / 65x faster, and 5x / 14x / 31x faster | 67% / 56% / 54% |
| Value with an omitted type (`assumedType`) | 5.9x / 5.3x faster | 67% |
| References by id | 1.2x / 1.9x faster | 150% |

- **Polymorphism is where the difference is largest.** The time of OOJS for the invalid documents does not change with the
  number of subtypes (2.8 to 3.1 µs from 3 to 50), while JSON Schema takes longer with more subtypes in both forms: with
  `if`/`then`/`else`, networknt 2.0.8 takes 13.3 µs with 3 subtypes and 86.6 µs with 50; with `oneOf`, 26.6 and 341 µs.
- **Where OOJS is slower: `uniqueItems` on numbers with decimals** (cases measured apart, not in the tables above): 2x
  slower than the fastest validator on decimals and 1.3x on integers mixed with decimals. It is faster on integers (1.2x)
  and on objects (1.4x to 1.5x).
- **Schema size:** the OOJS schema is smaller for polymorphism and `assumedType` and larger, by 12% to 55%, for the simple
  cases and inheritance, because OOJS declares each type and level that JSON Schema flattens or leaves out.
- **Features without an equivalent** in the other language, such as `const`, `anyOf`, `not` and tuples (JSON Schema only)
  or `extends`, `assumedType` and references by id (OOJS only), are listed in the
  [coverage matrix](../benchmark/README.md#coverage-json-schema-draft-07-and-oojs-10).

## What this does not show

- One machine, one JVM, one run (2 forks x 5 iterations); margins of about 4%, up to 24% on a few results.
- Times are for small sets of documents, in microseconds; only large arrays reach hundreds of microseconds.
- Draft-07 only, and only the Java implementations: other languages and drafts may differ.
- Parsing and schema loading are not measured here.
- The OOJS documents have three more properties at the root (`_type`, `$schema`, `$version`), the metadata the OOJS
  specification requires; the benchmark adds them and the validation of the rest of the document is the same.
