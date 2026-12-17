# Case study: validating openEHR JSON, JSON Schema vs OOJS

This page reports one measurement: validating openEHR Reference Model (RM) 1.0.2 data with the openEHR JSON Schema
and with an OOJS schema describing the same model, both in Java. It is a case study of one schema and one JSON Schema
validator. It is not a general comparison of the two languages.

The benchmark, the fixtures and the commands to reproduce it are in
[CaboLabs/openEHR-SDK, `benchmark/`](https://github.com/CaboLabs/openEHR-SDK/tree/master/benchmark).

## What was compared

| | JSON Schema | OOJS |
|---|---|---|
| Schema | `openehr_rm_1.0.2_all.json` from the openEHR SDK 2.7.12 | generated from it: same types, attributes and constraints |
| Validator | networknt json-schema-validator 1.0.73 | the OOJS Java implementation, commit `be671e5` |
| Polymorphism | `if`/`then` dispatch on `_type`, with a fallback type where `_type` is omitted | `extends`, discriminator, and `assumedType` for the fallback ([spec §6.2.1](../spec/oojs-spec.md)) |

Data: 2,770 documents. 649 are instances produced by `ingen` from openEHR templates (175), a minimal document for every
attribute and type (413), and edge values of dates, times, durations and URIs (61). The other 2,121 are variants of them
with one change each (missing or unknown `_type`, missing attribute, wrong JSON type, ...); 302 of those changes
(a missing `_type` where the declared type has no subtypes, for example) leave the document valid.

## Do both give the same results?

Yes, for all the 2,770 documents. Two results are the same when both validators report errors on the same nodes with the
same meaning. Getting there needed fixes in the openEHR JSON Schemas and serializer
(CaboLabs/openEHR-SDK#240, #241, #242, #244, #245, #246) and the addition of `assumedType` to OOJS.

## Schema size

| Schema | As is | Minified | Minified + gzip |
|---|---:|---:|---:|
| JSON Schema | 641.9 KiB | 157.6 KiB | 9.5 KiB |
| OOJS | 58.2 KiB | 32.0 KiB | 4.7 KiB |

## Validation time

Time to validate a whole set, lower is better, with the JMH error margin. Run twice, changing only the JVM garbage
collector: G1 (the default of this JVM) and Parallel (`-XX:+UseParallelGC`).

From an already parsed document:

| Set | Documents | JSON Schema, G1 | OOJS, G1 | | JSON Schema, Parallel | OOJS, Parallel | |
|---|---:|---:|---:|---:|---:|---:|---:|
| Minimal valid documents | 413 | 43.9 ms ± 1.6 | 4.25 ms ± 0.19 | **10x** | 41.8 ms ± 1.5 | 3.80 ms ± 0.21 | **11x** |
| Invalid documents | 1,819 | 454 ms ± 12 | 43.5 ms ± 0.9 | **10x** | 424 ms ± 3 | 39.4 ms ± 1.3 | **11x** |
| Compositions (5.0 MiB) | 25 | 24.3 s ± 7.9 | 14.6 ms ± 0.9 | **~1,700x** | 631 ms ± 16 | 13.0 ms ± 0.7 | **48x** |
| Other generated documents (9.2 MiB) | 150 | 11.6 s ± 3.4 | 15.4 ms ± 0.1 | **~760x** | 571 ms ± 80 | 13.7 ms ± 0.9 | **42x** |

From a JSON string, parsing included, OOJS is 8x faster on the small sets with both collectors, 20x and 12x on the large
ones with Parallel, and 560x and 290x with G1. Loading each schema and validating a first document in a new JVM takes
about the same: 349 ms and 293 ms (G1), 332 ms and 274 ms (Parallel), for JSON Schema and OOJS.

### How to read it

- **Small documents: 8-11x**, with both collectors. This is the part of the comparison that does not depend on JVM
  settings.
- **Large documents: 12-48x with the Parallel collector and 290-1,700x with G1.** On these documents the JSON Schema
  validator spends 81-87% of its time in G1 garbage collection pauses, against 3% with Parallel (measured with GC
  logs; a 6 GiB heap did not help G1). The G1 ratios describe this validator with this collector, and should not be
  quoted as a difference between the two languages.
- **Nesting depth.** With this schema the JSON Schema validation time roughly doubles with each level of nesting, with
  either collector, for documents that are only 1-2 KiB:

  | Nested levels | JSON Schema, G1 | JSON Schema, Parallel | OOJS |
  |---:|---:|---:|---:|
  | 12 | 147 ms | 24 ms | 0.6 ms |
  | 16 | 7.1 s | 651 ms | 0.6-1.0 ms |
  | 20 | 43.9 s | 16.8 s | 0.3-0.7 ms |

  OOJS validation grows linearly with the size of the document. We have not determined whether the cause is the
  validator or how the openEHR schema is written.
- The JSON Schema times on large sets vary by up to 50% between runs under G1: read them as orders of magnitude.

## What this does not show

- Only one JSON Schema validator was used. Others may behave differently.
- The openEHR schemas dispatch polymorphism with `if`/`then`, not `oneOf`. This case study says nothing about `oneOf`.
- One machine, one JDK. Absolute times will differ elsewhere; compare the validators within a column.
- It does not cover the features of the languages one by one. A benchmark of individual features, with `oneOf` and
  `if`/`then` variants of each schema, is planned.

## Environment

Measured on 2026-12-17 on a laptop: Intel Core i5-10210U (4 cores, 8 threads, 1.6 GHz base, up to 4.2 GHz), 15.3 GiB RAM,
Linux Mint 22.3 (kernel 6.8.0-147), `powersave` governor with turbo enabled, on AC power. OpenJDK 17.0.15 (BellSoft
Liberica), maximum heap 3.9 GiB, 8 GC threads, JMH 1.37 (4 warmup and 5 measurement iterations of 2 s, 2 forks),
Gradle 7.6.4.

During the G1 run the load average had a median of 8.1 (the JVM's own garbage collection), the CPU ran at a median of
1.7 GHz and no more than 74 C, and swap use did not change. During the Parallel run: median load 2.0, 2.6 GHz,
72 C at most, no change in swap. No other Gradle or Java process was running at the start or the end of either run.
The complete tables of machine state are in the
[benchmark README](https://github.com/CaboLabs/openEHR-SDK/blob/master/benchmark/README.md#environment).
