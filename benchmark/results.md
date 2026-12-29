# Results: feature-by-feature benchmark

Run on 2026-12-22, 05:48 to 06:57 (-03:00), with `tools/run.sh`. Method, rules and the coverage matrix are in the
[README](README.md). JSON Schema draft-07 with networknt 2.0.8 and 3.0.9, everit 1.14.6 and Justify 3.1.0; OOJS Java
implementation at commit `39dc104`. All validators agreed with the expected result on every document before the
measurement (`compare`: 91 combinations of case, schema and validator with networknt 2.0.8, and the same check with 3.0.9).

## Summary

Cases 01 to 13 (15 cases) are the comparison of the languages. Cases 14 measure one keyword, `uniqueItems`, by kind of item,
and are not part of the average or of the counts of comparisons.

- **One validator for all the cases:** networknt 2.0.8 is the fastest of the JSON Schema validators on average, and OOJS
  takes 0.27 of its time (about 3.7x faster; see "Average over 15 cases").
- **everit 1.14.6 is faster than networknt on valid documents** (0.77 of its time) and much slower on invalid ones (2.88).
- **networknt 3.0.9 is not faster than 2.0.8:** 1.20 of its time on average. On the plain structures the two are close
  (3.0.9 takes 0.88 to 1.15 of the time of 2.0.8); with polymorphism 3.0.9 takes 1.3 to 1.9 times as long.
- **Against the fastest JSON Schema validator of each case**, OOJS validated faster in all 30 comparisons (valid and
  invalid documents of 15 cases): 1.1x to 3.0x on plain structures, inheritance and id references, 4.3x to 65x with
  polymorphism, 5.3x and 5.9x with `assumedType`. The smallest margins (1.1x, 1.2x) are close to the noise.
- **Where OOJS is slower: `uniqueItems` on numbers with decimals.** 1.9x to 2.0x slower than the fastest on decimals and
  1.3x on a mix of integers and decimals. On integers it is 1.2x faster and on objects 1.4x to 1.5x.

## How to read it

- One machine, one JVM, one run of 2 forks x 5 iterations. The margin printed is the 99.9% JMH interval: median 4%, with
  a few results up to 24% (Justify and everit). Do not read differences smaller than the margins.
- The time is for the set of documents of the case, not per document.
- Parsing and schema loading are not in the time. Validation of JSON Schema with draft-07 only.
- "Fastest JSON Schema" is the fastest of the 4 validator versions and, where there are two, of the 2 schema variants. It
  can be a different validator in each row.
- The networknt 3.0.9 measurements run after the others, in a second build (2.x and 3.x cannot be on the same classpath).
- The average takes for each validator its faster schema form. Using only the `oneOf` schemas, OOJS takes 0.21 of the time
  of networknt 2.0.8, everit 1.51, networknt 3.0.9 1.17 and Justify 1.60.

## Environment

| | |
|---|---|
| Machine | laptop, Intel Core i5-10210U (4 cores, 8 threads, 1.6 GHz base, up to 4.2 GHz), 15.3 GiB RAM |
| OS | Linux Mint 22.3, kernel 6.8.0-155-generic, `powersave` governor, turbo enabled, on AC power |
| Java | OpenJDK 17.0.15+10 (BellSoft Liberica), default JVM options (G1), maximum heap 3.9 GiB |
| Build | JMH 1.37, 2 forks, 3 warmup and 5 measurement iterations of 1 s; Gradle wrapper of `java/` (8.8) |
| During the run | sampled every 35 s (117 samples): load average 1.1 / 1.6 / 2.9 (min / median / max), 7.1 GiB or more of available memory, swap 3.2 to 3.2 GiB, CPU 1.7 / 2.9 / 3.3 GHz, hottest sensor 69 / 72 C (median / max). The desktop session was open and a ClickHouse server running on the machine used part of one core at times. |

## Average over 15 cases

Time relative to networknt 2.0.8 (geometric mean, lower is faster).

| Validator | Valid documents | Invalid documents | All |
|---|---:|---:|---:|
| Justify 3.1.0 | 1.90 | 1.87 | 1.88 |
| everit 1.14.6 | 0.77 | 2.88 | 1.49 |
| networknt 2.0.8 | 1.00 | 1.00 | 1.00 |
| networknt 3.0.9 | 1.22 | 1.18 | 1.20 |
| OOJS Java | 0.24 | 0.30 | 0.27 |

## Size of the schemas (bytes)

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
| 14-unique-decimals | 291 / 206 / 160 B |  | 396 / 241 / 182 B | 117% of JSON Schema's |
| 14-unique-integers | 292 / 207 / 160 B |  | 397 / 242 / 180 B | 117% of JSON Schema's |
| 14-unique-mixed-numbers | 291 / 206 / 160 B |  | 401 / 246 / 184 B | 119% of JSON Schema's |
| 14-unique-objects | 530 / 312 / 180 B |  | 591 / 324 / 209 B | 104% of JSON Schema's |

## Validation time, per case

Time to validate all the valid documents of the case / all the invalid ones, once each (JMH average time, ±99.9% interval).

| Case | Documents (valid / invalid) | Fastest JSON Schema | OOJS | OOJS vs fastest JSON Schema | OOJS vs networknt 2.0.8, oneOf |
|---|---|---|---|---:|---:|
| 01-primitives | Primitive attributes | 1.73 µs ±4% (everit, json-schema) / 5.56 µs ±3% (networknt, json-schema) | 1.29 µs ±4% / 3.30 µs ±10% | 1.3x faster / 1.7x faster | 1.6x faster / 1.7x faster |
| 02-string-constraints | String constraints | 2.64 µs ±4% (everit, json-schema) / 5.66 µs ±5% (networknt, json-schema) | 1.40 µs ±4% / 2.93 µs ±2% | 1.9x faster / 1.9x faster | 2.1x faster / 1.9x faster |
| 03-number-constraints | Number constraints | 2.20 µs ±3% (everit, json-schema) / 5.82 µs ±2% (networknt, json-schema) | 1.78 µs ±5% / 3.32 µs ±4% | 1.2x faster / 1.8x faster | 2.1x faster / 1.8x faster |
| 04-arrays-of-primitives | Arrays of primitives | 11.4 µs ±4% (everit, json-schema) / 8.74 µs ±2% (networknt, json-schema) | 10.2 µs ±6% / 3.90 µs ±1% | 1.1x faster / 2.2x faster | 2.6x faster / 2.2x faster |
| 05-embedded-documents | Embedded documents | 3.24 µs ±5% (everit, json-schema) / 10.9 µs ±2% (networknt, json-schema) | 1.78 µs ±4% / 5.32 µs ±11% | 1.8x faster / 2.1x faster | 2.3x faster / 2.1x faster |
| 06-arrays-of-documents | Arrays of embedded documents | 57.5 µs ±4% (everit, json-schema) / 16.4 µs ±3% (networknt, json-schema) | 31.7 µs ±4% / 5.48 µs ±2% | 1.8x faster / 3.0x faster | 3.3x faster / 3.0x faster |
| 07-nesting-depth | Recursive nesting, valid documents of 5, 10, 20 and 40 levels | 24.9 µs ±6% (everit, json-schema) / 15.5 µs ±4% (networknt, json-schema) | 13.3 µs ±5% / 5.69 µs ±3% | 1.9x faster / 2.7x faster | 2.6x faster / 2.7x faster |
| 08-large-arrays | Arrays of 100 and 1,000 documents | 434.6 µs ±3% (everit, json-schema) / 402.0 µs ±5% (everit, json-schema) | 213.5 µs ±5% / 195.5 µs ±4% | 2.0x faster / 2.1x faster | 2.6x faster / 2.6x faster |
| 09-inheritance | Inheritance, three levels | 1.32 µs ±6% (everit, json-schema) / 5.60 µs ±7% (networknt, json-schema) | 1.07 µs ±6% / 3.82 µs ±2% | 1.2x faster / 1.5x faster | 1.7x faster / 1.5x faster |
| 10-polymorphism | Polymorphism with a discriminator, 3 subtypes | 27.2 µs ±4% (everit, json-schema-ifthen) / 13.3 µs ±4% (networknt, json-schema-ifthen) | 6.01 µs ±4% / 3.06 µs ±3% | 4.5x faster / 4.3x faster | 10.8x faster / 8.7x faster |
| 11-polymorphism-5-subtypes | Polymorphism with a discriminator, 5 subtypes | 44.1 µs ±6% (everit, json-schema-ifthen) / 15.3 µs ±3% (networknt, json-schema-ifthen) | 4.92 µs ±5% / 2.88 µs ±2% | 9.0x faster / 5.3x faster | 20.4x faster / 13.0x faster |
| 11-polymorphism-20-subtypes | Polymorphism with a discriminator, 20 subtypes | 316.2 µs ±5% (everit, json-schema-ifthen) / 38.0 µs ±3% (networknt, json-schema-ifthen) | 12.2 µs ±5% / 2.82 µs ±4% | 26.0x faster / 13.5x faster | 82.9x faster / 50.2x faster |
| 11-polymorphism-50-subtypes | Polymorphism with a discriminator, 50 subtypes | 1.64 ms ±4% (everit, json-schema-ifthen) / 86.6 µs ±5% (networknt, json-schema-ifthen) | 25.2 µs ±5% / 2.78 µs ±5% | 65.3x faster / 31.1x faster | 225.3x faster / 122.8x faster |
| 12-assumed-type | A value whose type may be omitted (OOJS assumedType, JSON Schema fallback) | 9.79 µs ±5% (networknt, json-schema) / 15.5 µs ±4% (networknt, json-schema) | 1.67 µs ±4% / 2.94 µs ±4% | 5.9x faster / 5.3x faster | 5.9x faster / 5.3x faster |
| 13-id-references | References by id | 3.01 µs ±3% (everit, json-schema) / 5.19 µs ±3% (networknt, json-schema) | 2.54 µs ±6% / 2.67 µs ±6% | 1.2x faster / 1.9x faster | 1.3x faster / 1.9x faster |
| 14-unique-decimals | uniqueItems on decimals | 5.82 µs ±4% (everit, json-schema) / 5.81 µs ±6% (networknt, json-schema) | 11.7 µs ±3% / 11.2 µs ±4% | 2.0x slower / 1.9x slower | 1.9x slower / 1.9x slower |
| 14-unique-integers | uniqueItems on integers | 5.15 µs ±5% (everit, json-schema) / 5.07 µs ±4% (networknt, json-schema) | 4.47 µs ±4% / 4.19 µs ±5% | 1.2x faster / 1.2x faster | 1.3x faster / 1.2x faster |
| 14-unique-mixed-numbers | uniqueItems on mixed-numbers | 6.47 µs ±4% (networknt, json-schema) / 5.98 µs ±3% (networknt, json-schema) | 8.38 µs ±7% / 7.92 µs ±6% | 1.3x slower / 1.3x slower | 1.3x slower / 1.3x slower |
| 14-unique-objects | uniqueItems on objects | 13.8 µs ±5% (networknt, json-schema) / 11.1 µs ±3% (networknt, json-schema) | 9.09 µs ±4% / 7.96 µs ±5% | 1.5x faster / 1.4x faster | 1.5x faster / 1.4x faster |

## Validation time, every validator and schema


### 01-primitives: Primitive attributes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 2.81 µs ±7% | 7.37 µs ±4% |
| json-schema | everit 1.14.6 | 1.73 µs ±4% | 24.6 µs ±2% |
| json-schema | networknt 2.0.8 | 2.11 µs ±4% | 5.56 µs ±3% |
| json-schema | networknt 3.0.9 | 2.36 µs ±5% | 5.92 µs ±5% |
| oojs | OOJS Java | 1.29 µs ±4% | 3.30 µs ±10% |

### 02-string-constraints: String constraints

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 3.04 µs ±4% | 6.69 µs ±4% |
| json-schema | everit 1.14.6 | 2.64 µs ±4% | 24.7 µs ±4% |
| json-schema | networknt 2.0.8 | 2.92 µs ±5% | 5.66 µs ±5% |
| json-schema | networknt 3.0.9 | 3.04 µs ±7% | 5.95 µs ±4% |
| oojs | OOJS Java | 1.40 µs ±4% | 2.93 µs ±2% |

### 03-number-constraints: Number constraints

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 3.95 µs ±7% | 6.63 µs ±4% |
| json-schema | everit 1.14.6 | 2.20 µs ±3% | 25.4 µs ±3% |
| json-schema | networknt 2.0.8 | 3.74 µs ±4% | 5.82 µs ±2% |
| json-schema | networknt 3.0.9 | 3.31 µs ±5% | 5.90 µs ±5% |
| oojs | OOJS Java | 1.78 µs ±5% | 3.32 µs ±4% |

### 04-arrays-of-primitives: Arrays of primitives

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 35.7 µs ±4% | 12.3 µs ±2% |
| json-schema | everit 1.14.6 | 11.4 µs ±4% | 25.9 µs ±5% |
| json-schema | networknt 2.0.8 | 26.0 µs ±4% | 8.74 µs ±2% |
| json-schema | networknt 3.0.9 | 27.9 µs ±4% | 9.30 µs ±4% |
| oojs | OOJS Java | 10.2 µs ±6% | 3.90 µs ±1% |

### 05-embedded-documents: Embedded documents

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 5.56 µs ±4% | 15.3 µs ±2% |
| json-schema | everit 1.14.6 | 3.24 µs ±5% | 30.1 µs ±6% |
| json-schema | networknt 2.0.8 | 4.03 µs ±4% | 10.9 µs ±2% |
| json-schema | networknt 3.0.9 | 4.40 µs ±6% | 11.8 µs ±7% |
| oojs | OOJS Java | 1.78 µs ±4% | 5.32 µs ±11% |

### 06-arrays-of-documents: Arrays of embedded documents

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 148.4 µs ±4% | 22.7 µs ±2% |
| json-schema | everit 1.14.6 | 57.5 µs ±4% | 25.9 µs ±4% |
| json-schema | networknt 2.0.8 | 104.9 µs ±4% | 16.4 µs ±3% |
| json-schema | networknt 3.0.9 | 117.3 µs ±4% | 17.6 µs ±5% |
| oojs | OOJS Java | 31.7 µs ±4% | 5.48 µs ±2% |

### 07-nesting-depth: Recursive nesting, valid documents of 5, 10, 20 and 40 levels

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 113.4 µs ±15% | 30.1 µs ±5% |
| json-schema | everit 1.14.6 | 24.9 µs ±6% | 21.2 µs ±3% |
| json-schema | networknt 2.0.8 | 35.2 µs ±4% | 15.5 µs ±4% |
| json-schema | networknt 3.0.9 | 39.1 µs ±6% | 17.8 µs ±6% |
| oojs | OOJS Java | 13.3 µs ±5% | 5.69 µs ±3% |

### 08-large-arrays: Arrays of 100 and 1,000 documents

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 928.1 µs ±7% | 836.3 µs ±4% |
| json-schema | everit 1.14.6 | 434.6 µs ±3% | 402.0 µs ±5% |
| json-schema | networknt 2.0.8 | 548.6 µs ±3% | 500.4 µs ±2% |
| json-schema | networknt 3.0.9 | 600.3 µs ±5% | 557.2 µs ±7% |
| oojs | OOJS Java | 213.5 µs ±5% | 195.5 µs ±4% |

### 09-inheritance: Inheritance, three levels

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 2.03 µs ±4% | 7.43 µs ±3% |
| json-schema | everit 1.14.6 | 1.32 µs ±6% | 22.0 µs ±5% |
| json-schema | networknt 2.0.8 | 1.83 µs ±7% | 5.60 µs ±7% |
| json-schema | networknt 3.0.9 | 1.93 µs ±7% | 5.97 µs ±4% |
| oojs | OOJS Java | 1.07 µs ±6% | 3.82 µs ±2% |

### 10-polymorphism: Polymorphism with a discriminator, 3 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 189.7 µs ±7% | 56.8 µs ±3% |
| json-schema | everit 1.14.6 | 111.6 µs ±4% | 121.8 µs ±6% |
| json-schema | networknt 2.0.8 | 64.8 µs ±4% | 26.6 µs ±6% |
| json-schema | networknt 3.0.9 | 85.7 µs ±5% | 34.6 µs ±7% |
| json-schema-ifthen | Justify 3.1.0 | 106.4 µs ±3% | 35.0 µs ±4% |
| json-schema-ifthen | everit 1.14.6 | 27.2 µs ±4% | 37.1 µs ±5% |
| json-schema-ifthen | networknt 2.0.8 | 42.6 µs ±4% | 13.3 µs ±4% |
| json-schema-ifthen | networknt 3.0.9 | 60.6 µs ±5% | 17.2 µs ±6% |
| oojs | OOJS Java | 6.01 µs ±4% | 3.06 µs ±3% |

### 11-polymorphism-5-subtypes: Polymorphism with a discriminator, 5 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 220.9 µs ±5% | 71.4 µs ±2% |
| json-schema | everit 1.14.6 | 68.1 µs ±7% | 124.4 µs ±4% |
| json-schema | networknt 2.0.8 | 100.5 µs ±4% | 37.6 µs ±3% |
| json-schema | networknt 3.0.9 | 149.0 µs ±6% | 50.9 µs ±6% |
| json-schema-ifthen | Justify 3.1.0 | 150.9 µs ±6% | 47.3 µs ±5% |
| json-schema-ifthen | everit 1.14.6 | 44.1 µs ±6% | 48.6 µs ±5% |
| json-schema-ifthen | networknt 2.0.8 | 55.7 µs ±5% | 15.3 µs ±3% |
| json-schema-ifthen | networknt 3.0.9 | 90.8 µs ±4% | 21.3 µs ±4% |
| oojs | OOJS Java | 4.92 µs ±5% | 2.88 µs ±2% |

### 11-polymorphism-20-subtypes: Polymorphism with a discriminator, 20 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 1.73 ms ±5% | 225.7 µs ±5% |
| json-schema | everit 1.14.6 | 752.9 µs ±4% | 395.1 µs ±3% |
| json-schema | networknt 2.0.8 | 1.01 ms ±7% | 141.3 µs ±4% |
| json-schema | networknt 3.0.9 | 1.56 ms ±6% | 204.6 µs ±6% |
| json-schema-ifthen | Justify 3.1.0 | 1.47 ms ±4% | 182.9 µs ±4% |
| json-schema-ifthen | everit 1.14.6 | 316.2 µs ±5% | 134.3 µs ±8% |
| json-schema-ifthen | networknt 2.0.8 | 352.3 µs ±5% | 38.0 µs ±3% |
| json-schema-ifthen | networknt 3.0.9 | 671.2 µs ±7% | 61.5 µs ±5% |
| oojs | OOJS Java | 12.2 µs ±5% | 2.82 µs ±4% |

### 11-polymorphism-50-subtypes: Polymorphism with a discriminator, 50 subtypes

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 10.96 ms ±24% | 558.8 µs ±4% |
| json-schema | everit 1.14.6 | 4.31 ms ±6% | 1.00 ms ±8% |
| json-schema | networknt 2.0.8 | 5.67 ms ±3% | 341.3 µs ±3% |
| json-schema | networknt 3.0.9 | 8.89 ms ±5% | 493.3 µs ±6% |
| json-schema-ifthen | Justify 3.1.0 | 9.57 ms ±15% | 468.6 µs ±4% |
| json-schema-ifthen | everit 1.14.6 | 1.64 ms ±4% | 312.5 µs ±8% |
| json-schema-ifthen | networknt 2.0.8 | 1.72 ms ±7% | 86.6 µs ±5% |
| json-schema-ifthen | networknt 3.0.9 | 3.34 ms ±5% | 143.4 µs ±6% |
| oojs | OOJS Java | 25.2 µs ±5% | 2.78 µs ±5% |

### 12-assumed-type: A value whose type may be omitted (OOJS assumedType, JSON Schema fallback)

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 32.9 µs ±5% | 35.7 µs ±4% |
| json-schema | everit 1.14.6 | 13.5 µs ±4% | 67.0 µs ±5% |
| json-schema | networknt 2.0.8 | 9.79 µs ±5% | 15.5 µs ±4% |
| json-schema | networknt 3.0.9 | 12.2 µs ±5% | 18.1 µs ±8% |
| json-schema-ifthen | Justify 3.1.0 | 29.4 µs ±7% | 33.0 µs ±3% |
| json-schema-ifthen | everit 1.14.6 | 23.8 µs ±6% | 73.1 µs ±7% |
| json-schema-ifthen | networknt 2.0.8 | 17.6 µs ±4% | 19.6 µs ±7% |
| json-schema-ifthen | networknt 3.0.9 | 20.8 µs ±6% | 22.7 µs ±5% |
| oojs | OOJS Java | 1.67 µs ±4% | 2.94 µs ±4% |

### 13-id-references: References by id

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 4.36 µs ±5% | 6.46 µs ±3% |
| json-schema | everit 1.14.6 | 3.01 µs ±3% | 17.8 µs ±3% |
| json-schema | networknt 2.0.8 | 3.28 µs ±4% | 5.19 µs ±3% |
| json-schema | networknt 3.0.9 | 3.62 µs ±5% | 5.60 µs ±7% |
| oojs | OOJS Java | 2.54 µs ±6% | 2.67 µs ±6% |

### 14-unique-decimals: uniqueItems on decimals

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 8.93 µs ±6% | 7.81 µs ±2% |
| json-schema | everit 1.14.6 | 5.82 µs ±4% | 8.56 µs ±3% |
| json-schema | networknt 2.0.8 | 6.27 µs ±10% | 5.81 µs ±6% |
| json-schema | networknt 3.0.9 | 7.09 µs ±6% | 6.80 µs ±4% |
| oojs | OOJS Java | 11.7 µs ±3% | 11.2 µs ±4% |

### 14-unique-integers: uniqueItems on integers

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 12.7 µs ±7% | 11.1 µs ±5% |
| json-schema | everit 1.14.6 | 5.15 µs ±5% | 8.03 µs ±6% |
| json-schema | networknt 2.0.8 | 5.87 µs ±5% | 5.07 µs ±4% |
| json-schema | networknt 3.0.9 | 6.74 µs ±6% | 6.53 µs ±5% |
| oojs | OOJS Java | 4.47 µs ±4% | 4.19 µs ±5% |

### 14-unique-mixed-numbers: uniqueItems on mixed-numbers

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 14.6 µs ±6% | 12.6 µs ±3% |
| json-schema | everit 1.14.6 | 21.1 µs ±4% | 24.9 µs ±9% |
| json-schema | networknt 2.0.8 | 6.47 µs ±4% | 5.98 µs ±3% |
| json-schema | networknt 3.0.9 | 7.33 µs ±7% | 7.48 µs ±14% |
| oojs | OOJS Java | 8.38 µs ±7% | 7.92 µs ±6% |

### 14-unique-objects: uniqueItems on objects

| Schema | Validator | Valid documents | Invalid documents |
|---|---|---:|---:|
| json-schema | Justify 3.1.0 | 31.6 µs ±6% | 26.6 µs ±3% |
| json-schema | everit 1.14.6 | 35.9 µs ±5% | 41.7 µs ±18% |
| json-schema | networknt 2.0.8 | 13.8 µs ±5% | 11.1 µs ±3% |
| json-schema | networknt 3.0.9 | 15.4 µs ±8% | 12.8 µs ±6% |
| oojs | OOJS Java | 9.09 µs ±4% | 7.96 µs ±5% |
