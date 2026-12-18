# Results: feature-by-feature benchmark

Run on 2026-12-17, 09:56 to 10:39 (-03:00). Method, rules and the coverage matrix are in the [README](README.md).
JSON Schema draft-07 with networknt 2.0.8, everit 1.14.4 and Justify 3.1.0; OOJS Java implementation at the commit of
this branch. All validators agreed with the expected result on every document before the measurement
(`compare`: 68 combinations of case, schema and validator).

## Summary

Of the 30 comparisons (15 cases, valid and invalid documents of each) OOJS validated faster than the fastest JSON Schema
validator and schema in 26 and slower in 4. All ratios are against the fastest of the 3 validators and, for polymorphism, the
faster of the `oneOf` and `if`/`then` schemas, so they are the smallest the benchmark can show. Times are for a small set
of documents (microseconds): see "How to read it".

- **Where OOJS is faster: polymorphism.** On the invalid documents, OOJS takes 4.3 to 4.6 µs with 3, 5, 20 or 50 subtypes.
  JSON Schema with `if`/`then`/`else` grows with the subtypes (networknt 12.5, 14.3, 35.6 and 77.8 µs, everit 34, 45 and 288 µs at 3, 5 and 50), and with `oneOf` more (networknt 26.1 µs with 3 subtypes, 329 µs with 50). With 50
  subtypes OOJS is 18x to 23x faster than the best JSON Schema result and 76x to 79x faster than networknt with `oneOf`
  (valid and invalid documents).
  For the valid documents the sets have more items with more subtypes, so compare the ratios, not the times between cases: 3.1x faster than the best JSON Schema with 5
  subtypes, 9.3x with 20 and 22.7x with 50.
- **Where OOJS is faster by a smaller factor: plain structures.** Primitives, string and number constraints, embedded
  documents, arrays of documents, nesting and large arrays: 1.1x to 2.1x faster.
  `assumedType` against the JSON Schema fallback: 3.0x and 3.7x faster.
- **Where OOJS is slower:**
  - Inheritance, 3 levels (case 09): 1.9x slower on valid and 1.4x slower on invalid documents than the best JSON Schema
    result (everit and networknt).
  - Id references (case 13), valid documents: 2.2x slower than everit; the invalid ones are 1.4x faster.
  - Arrays of primitives (case 04), valid documents: 1.1x slower than everit; the invalid ones are 1.3x faster than networknt.
  - Reading the code (not profiled): `TypeDef.effectiveProperties()` and `effectiveRequired()` build a new map or list
    from the supertype chain at every call, which the validator makes for each object; and `uniqueItems`
    serializes every item to a JSON string with Jackson to compare it. These may explain the cases above.
- **Size.** The OOJS schema, minified, is 54% to 74% of the JSON Schema for polymorphism (the more subtypes, the
  smaller), 67% for `assumedType`, 84% to 93% for embedded documents, arrays of documents, nesting and large arrays, and
  larger in the simplest cases: 112% to 114% for primitives, constraints and arrays; 155% for inheritance (the
  OOJS schema declares each level and JSON Schema is flattened into one); 150% for id references (OOJS declares the
  `Customer` and `Item` types the ids point to). Gzipped, the OOJS schema is 101% to 114% of the JSON Schema for the structural cases, 128% to 133% for id references and
  inheritance, and 61% to 95% for polymorphism and `assumedType` (61% with 50 subtypes).

## How to read it

- One machine, one JVM, one run of 2 forks x 5 iterations. The margin printed is the 99.9% JMH interval; a few results
  have margins above 10% (for example 01-primitives, invalid documents, networknt: 24%); do not read differences smaller
  than that.
- The time is for the set of documents of the case (1 to 7 invalid documents, 2 to 4 valid ones, of different sizes), not
  per document. A set of 1,100 documents (case 08) takes about 0.3 ms; the others take a few microseconds.
- Parsing and schema loading are not in the time. Validation of JSON Schema with draft-07 only.
- Case 07 and 08 mix documents of different size (5 to 40 levels; 100 and 1,000 items). The polymorphism cases use more
  items with more subtypes in the valid documents, so their times grow with the number of subtypes for every validator.
- The openEHR case study ([docs](../docs/benchmark-openehr-rm.md)) measures a real schema. Its ratios (1.7x to 3.9x
  against networknt 2.0.8) are higher than the structural cases here (1.1x to 2.1x) and lower than the polymorphism cases
  with many subtypes; that schema is large and its polymorphism is written with `if`/`then`, as in the `ifthen` variants here.

## Environment

| | |
|---|---|
| Machine | laptop, Intel Core i5-10210U (4 cores, 8 threads, 1.6 GHz base, up to 4.2 GHz), 15.3 GiB RAM |
| OS | Linux Mint 22.3, kernel 6.8.0-147-generic, `intel_pstate` `powersave`, turbo enabled, on AC power |
| Java | OpenJDK 17.0.15+10 (BellSoft Liberica), default JVM options (G1), maximum heap 3.9 GiB |
| Build | JMH 1.37, 2 forks, 3 warmup and 5 measurement iterations of 1 s; Gradle wrapper of `java/` (8.8) |
| Validators | networknt 2.0.8, everit 1.14.4, Justify 3.1.0 (with Joy 2.1.0); OOJS Java of this repository |
| During the run | sampled every minute (44 samples): load average 1.3 / 1.6 / 2.0 (min / median / max), 6.0 GiB or more of available memory, swap 4.7 GiB used and constant, CPU 1.6 / 2.5 / 3.2 GHz, hottest sensor 67 / 70 / 82 C. No other Gradle daemon or benchmark was running; the desktop session was open. |

## Size of the schemas

| Case | JSON Schema (as is / minified / gzip) | JSON Schema, if/then | OOJS (as is / minified / gzip) | OOJS minified is |
|---|---|---|---|---:|
| 01-primitives | 358 / 244 / 170 B |  | 485 / 277 / 191 B | 114% of JSON Schema's |
| 02-string-constraints | 497 / 328 / 216 B |  | 657 / 370 / 243 B | 113% of JSON Schema's |
| 03-number-constraints | 532 / 341 / 216 B |  | 704 / 383 / 243 B | 112% of JSON Schema's |
| 04-arrays-of-primitives | 472 / 307 / 198 B |  | 623 / 348 / 225 B | 113% of JSON Schema's |
| 05-embedded-documents | 1,086 / 655 / 268 B |  | 1,021 / 547 / 270 B | 84% of JSON Schema's |
| 06-arrays-of-documents | 763 / 455 / 235 B |  | 794 / 423 / 245 B | 93% of JSON Schema's |
| 07-nesting-depth | 394 / 249 / 168 B |  | 353 / 216 / 170 B | 87% of JSON Schema's |
| 08-large-arrays | 562 / 350 / 195 B |  | 564 / 309 / 196 B | 88% of JSON Schema's |
| 09-inheritance | 484 / 330 / 199 B |  | 896 / 510 / 265 B | 155% of JSON Schema's |
| 10-polymorphism | 1,995 / 1,079 / 325 B | 2,715 / 1,336 / 351 B | 1,499 / 801 / 306 B | 74% of JSON Schema's |
| 11-polymorphism-5-subtypes | 2,740 / 1,393 / 296 B | 4,083 / 1,797 / 325 B | 1,835 / 936 / 281 B | 67% of JSON Schema's |
| 11-polymorphism-20-subtypes | 9,985 / 4,933 / 437 B | 19,963 / 6,577 / 516 B | 5,656 / 2,777 / 331 B | 56% of JSON Schema's |
| 11-polymorphism-50-subtypes | 24,505 / 12,043 / 703 B | 72,013 / 16,177 / 857 B | 13,306 / 6,467 / 426 B | 54% of JSON Schema's |
| 12-assumed-type | 1,290 / 703 / 260 B | 3,582 / 1,379 / 318 B | 870 / 469 / 235 B | 67% of JSON Schema's |
| 13-id-references | 420 / 284 / 188 B |  | 779 / 427 / 241 B | 150% of JSON Schema's |

## Validation time, per case

Time to validate all the valid documents of the case / all the invalid ones, once each (JMH average time, 99.9%
interval as a percentage). "Fastest JSON Schema" is the fastest of the 3 validators and, where there are two, of the 2
schema variants; the name of the validator and the schema is in parentheses. The last column compares with networknt 2.0.8
on the `oneOf` (or only) schema.

Time to validate all the valid documents of the case / all the invalid ones, once each (JMH average time, ±99.9% interval).

| Case | Documents (valid / invalid) | Fastest JSON Schema | OOJS | OOJS vs fastest JSON Schema | OOJS vs networknt 2.0.8, oneOf |
|---|---|---|---|---:|---:|
| 01-primitives | Primitive attributes | 1.64 µs ±3% (everit, json-schema) / 5.08 µs ±24% (networknt, json-schema) | 1.40 µs ±3% / 3.83 µs ±1% | 1.2x faster / 1.3x faster | 1.5x faster / 1.3x faster |
| 02-string-constraints | String constraints | 2.48 µs ±3% (everit, json-schema) / 5.80 µs ±2% (networknt, json-schema) | 2.19 µs ±8% / 3.99 µs ±1% | 1.1x faster / 1.5x faster | 1.2x faster / 1.5x faster |
| 03-number-constraints | Number constraints | 2.07 µs ±1% (everit, json-schema) / 5.58 µs ±4% (networknt, json-schema) | 1.29 µs ±1% / 3.08 µs ±2% | 1.6x faster / 1.8x faster | 2.7x faster / 1.8x faster |
| 04-arrays-of-primitives | Arrays of primitives | 10.7 µs ±1% (everit, json-schema) / 8.32 µs ±2% (networknt, json-schema) | 12.0 µs ±2% / 6.58 µs ±3% | 1.1x slower / 1.3x faster | 2.1x faster / 1.3x faster |
| 05-embedded-documents | Embedded documents | 3.26 µs ±21% (everit, json-schema) / 10.4 µs ±1% (networknt, json-schema) | 2.51 µs ±2% / 6.77 µs ±5% | 1.3x faster / 1.5x faster | 1.5x faster / 1.5x faster |
| 06-arrays-of-documents | Arrays of embedded documents | 53.5 µs ±2% (everit, json-schema) / 15.4 µs ±2% (networknt, json-schema) | 38.3 µs ±2% / 7.24 µs ±1% | 1.4x faster / 2.1x faster | 2.6x faster / 2.1x faster |
| 07-nesting-depth | Recursive nesting, valid documents of 5, 10, 20 and 40 levels | 25.0 µs ±13% (everit, json-schema) / 14.6 µs ±1% (networknt, json-schema) | 16.5 µs ±2% / 8.79 µs ±1% | 1.5x faster / 1.7x faster | 2.2x faster / 1.7x faster |
| 08-large-arrays | Arrays of 100 and 1,000 documents | 407.4 µs ±4% (everit, json-schema) / 395.3 µs ±9% (everit, json-schema) | 280.4 µs ±2% / 255.1 µs ±2% | 1.5x faster / 1.5x faster | 1.9x faster / 1.9x faster |
| 09-inheritance | Inheritance, three levels | 1.23 µs ±2% (everit, json-schema) / 5.37 µs ±3% (networknt, json-schema) | 2.36 µs ±2% / 7.60 µs ±2% | 1.9x slower / 1.4x slower | 1.4x slower / 1.4x slower |
| 10-polymorphism | Polymorphism with a discriminator, 3 subtypes | 25.5 µs ±2% (everit, json-schema-ifthen) / 12.5 µs ±3% (networknt, json-schema-ifthen) | 14.6 µs ±1% / 4.63 µs ±3% | 1.7x faster / 2.7x faster | 4.1x faster / 5.6x faster |
| 11-polymorphism-5-subtypes | Polymorphism with a discriminator, 5 subtypes | 40.6 µs ±2% (everit, json-schema-ifthen) / 14.3 µs ±1% (networknt, json-schema-ifthen) | 13.0 µs ±4% / 4.30 µs ±3% | 3.1x faster / 3.3x faster | 7.2x faster / 8.1x faster |
| 11-polymorphism-20-subtypes | Polymorphism with a discriminator, 20 subtypes | 299.8 µs ±2% (everit, json-schema-ifthen) / 35.6 µs ±2% (networknt, json-schema-ifthen) | 32.4 µs ±2% / 4.31 µs ±1% | 9.3x faster / 8.3x faster | 28.8x faster / 30.3x faster |
| 11-polymorphism-50-subtypes | Polymorphism with a discriminator, 50 subtypes | 1.51 ms ±2% (everit, json-schema-ifthen) / 77.8 µs ±2% (networknt, json-schema-ifthen) | 66.7 µs ±7% / 4.34 µs ±3% | 22.7x faster / 17.9x faster | 79.0x faster / 75.8x faster |
| 12-assumed-type | A value whose type may be omitted (OOJS assumedType, JSON Schema fallback) | 9.21 µs ±1% (networknt, json-schema) / 14.5 µs ±1% (networknt, json-schema) | 3.09 µs ±3% / 3.89 µs ±3% | 3.0x faster / 3.7x faster | 3.0x faster / 3.7x faster |
| 13-id-references | References by id | 2.85 µs ±1% (everit, json-schema) / 4.90 µs ±3% (networknt, json-schema) | 6.25 µs ±3% / 3.41 µs ±1% | 2.2x slower / 1.4x faster | 2.0x slower / 1.4x faster |

## Validation time, every validator and schema

### 01-primitives: Primitive attributes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 2.56 µs ±2% | 7.14 µs ±3% |
| json-schema | everit 1.14.4 | 1.64 µs ±3% | 25.7 µs ±5% |
| json-schema | networknt 2.0.8 | 2.10 µs ±7% | 5.08 µs ±24% |
| oojs | OOJS Java | 1.40 µs ±3% | 3.83 µs ±1% |

### 02-string-constraints: String constraints

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 2.86 µs ±1% | 6.32 µs ±2% |
| json-schema | everit 1.14.4 | 2.48 µs ±3% | 23.8 µs ±3% |
| json-schema | networknt 2.0.8 | 2.66 µs ±4% | 5.80 µs ±2% |
| oojs | OOJS Java | 2.19 µs ±8% | 3.99 µs ±1% |

### 03-number-constraints: Number constraints

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 3.48 µs ±2% | 6.35 µs ±3% |
| json-schema | everit 1.14.4 | 2.07 µs ±1% | 24.2 µs ±3% |
| json-schema | networknt 2.0.8 | 3.54 µs ±2% | 5.58 µs ±4% |
| oojs | OOJS Java | 1.29 µs ±1% | 3.08 µs ±2% |

### 04-arrays-of-primitives: Arrays of primitives

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 33.3 µs ±2% | 11.7 µs ±3% |
| json-schema | everit 1.14.4 | 10.7 µs ±1% | 24.8 µs ±4% |
| json-schema | networknt 2.0.8 | 24.8 µs ±3% | 8.32 µs ±2% |
| oojs | OOJS Java | 12.0 µs ±2% | 6.58 µs ±3% |

### 05-embedded-documents: Embedded documents

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 5.48 µs ±3% | 13.8 µs ±2% |
| json-schema | everit 1.14.4 | 3.26 µs ±21% | 27.8 µs ±6% |
| json-schema | networknt 2.0.8 | 3.82 µs ±1% | 10.4 µs ±1% |
| oojs | OOJS Java | 2.51 µs ±2% | 6.77 µs ±5% |

### 06-arrays-of-documents: Arrays of embedded documents

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 137.0 µs ±3% | 21.8 µs ±2% |
| json-schema | everit 1.14.4 | 53.5 µs ±2% | 25.1 µs ±3% |
| json-schema | networknt 2.0.8 | 99.8 µs ±2% | 15.4 µs ±2% |
| oojs | OOJS Java | 38.3 µs ±2% | 7.24 µs ±1% |

### 07-nesting-depth: Recursive nesting, valid documents of 5, 10, 20 and 40 levels

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 89.3 µs ±4% | 28.9 µs ±3% |
| json-schema | everit 1.14.4 | 25.0 µs ±13% | 20.3 µs ±2% |
| json-schema | networknt 2.0.8 | 36.2 µs ±20% | 14.6 µs ±1% |
| oojs | OOJS Java | 16.5 µs ±2% | 8.79 µs ±1% |

### 08-large-arrays: Arrays of 100 and 1,000 documents

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 825.9 µs ±2% | 791.8 µs ±3% |
| json-schema | everit 1.14.4 | 407.4 µs ±4% | 395.3 µs ±9% |
| json-schema | networknt 2.0.8 | 524.0 µs ±2% | 475.3 µs ±5% |
| oojs | OOJS Java | 280.4 µs ±2% | 255.1 µs ±2% |

### 09-inheritance: Inheritance, three levels

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 2.23 µs ±21% | 7.17 µs ±3% |
| json-schema | everit 1.14.4 | 1.23 µs ±2% | 20.3 µs ±2% |
| json-schema | networknt 2.0.8 | 1.70 µs ±1% | 5.37 µs ±3% |
| oojs | OOJS Java | 2.36 µs ±2% | 7.60 µs ±2% |

### 10-polymorphism: Polymorphism with a discriminator, 3 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 174.0 µs ±3% | 52.7 µs ±3% |
| json-schema | everit 1.14.4 | 104.3 µs ±1% | 115.1 µs ±3% |
| json-schema | networknt 2.0.8 | 60.0 µs ±2% | 26.1 µs ±2% |
| json-schema-ifthen | Justify 3.1.0 | 108.3 µs ±19% | 33.4 µs ±3% |
| json-schema-ifthen | everit 1.14.4 | 25.5 µs ±2% | 34.2 µs ±5% |
| json-schema-ifthen | networknt 2.0.8 | 39.4 µs ±2% | 12.5 µs ±3% |
| oojs | OOJS Java | 14.6 µs ±1% | 4.63 µs ±3% |

### 11-polymorphism-5-subtypes: Polymorphism with a discriminator, 5 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 212.8 µs ±2% | 66.4 µs ±1% |
| json-schema | everit 1.14.4 | 65.9 µs ±1% | 116.4 µs ±2% |
| json-schema | networknt 2.0.8 | 93.2 µs ±3% | 34.8 µs ±2% |
| json-schema-ifthen | Justify 3.1.0 | 139.4 µs ±2% | 43.5 µs ±1% |
| json-schema-ifthen | everit 1.14.4 | 40.6 µs ±2% | 45.2 µs ±3% |
| json-schema-ifthen | networknt 2.0.8 | 52.4 µs ±3% | 14.3 µs ±1% |
| oojs | OOJS Java | 13.0 µs ±4% | 4.30 µs ±3% |

### 11-polymorphism-20-subtypes: Polymorphism with a discriminator, 20 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 1.63 ms ±2% | 211.1 µs ±3% |
| json-schema | everit 1.14.4 | 709.8 µs ±8% | 380.5 µs ±2% |
| json-schema | networknt 2.0.8 | 932.5 µs ±2% | 130.7 µs ±3% |
| json-schema-ifthen | Justify 3.1.0 | 1.37 ms ±3% | 166.2 µs ±4% |
| json-schema-ifthen | everit 1.14.4 | 299.8 µs ±2% | 125.2 µs ±7% |
| json-schema-ifthen | networknt 2.0.8 | 328.1 µs ±4% | 35.6 µs ±2% |
| oojs | OOJS Java | 32.4 µs ±2% | 4.31 µs ±1% |

### 11-polymorphism-50-subtypes: Polymorphism with a discriminator, 50 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 8.91 ms ±3% | 525.0 µs ±2% |
| json-schema | everit 1.14.4 | 4.05 ms ±3% | 932.9 µs ±4% |
| json-schema | networknt 2.0.8 | 5.27 ms ±1% | 328.9 µs ±3% |
| json-schema-ifthen | Justify 3.1.0 | 8.21 ms ±2% | 435.1 µs ±1% |
| json-schema-ifthen | everit 1.14.4 | 1.51 ms ±2% | 288.3 µs ±4% |
| json-schema-ifthen | networknt 2.0.8 | 1.57 ms ±2% | 77.8 µs ±2% |
| oojs | OOJS Java | 66.7 µs ±7% | 4.34 µs ±3% |

### 12-assumed-type: A value whose type may be omitted (OOJS assumedType, JSON Schema fallback)

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 30.3 µs ±1% | 33.5 µs ±3% |
| json-schema | everit 1.14.4 | 12.6 µs ±1% | 71.9 µs ±20% |
| json-schema | networknt 2.0.8 | 9.21 µs ±1% | 14.5 µs ±1% |
| json-schema-ifthen | Justify 3.1.0 | 27.6 µs ±1% | 31.5 µs ±2% |
| json-schema-ifthen | everit 1.14.4 | 24.0 µs ±4% | 69.8 µs ±5% |
| json-schema-ifthen | networknt 2.0.8 | 16.3 µs ±3% | 18.4 µs ±4% |
| oojs | OOJS Java | 3.09 µs ±3% | 3.89 µs ±3% |

### 13-id-references: References by id

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 3.86 µs ±3% | 6.79 µs ±19% |
| json-schema | everit 1.14.4 | 2.85 µs ±1% | 16.8 µs ±3% |
| json-schema | networknt 2.0.8 | 3.06 µs ±2% | 4.90 µs ±3% |
| oojs | OOJS Java | 6.25 µs ±3% | 3.41 µs ±1% |
