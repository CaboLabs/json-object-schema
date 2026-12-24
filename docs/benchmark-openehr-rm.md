# Case study: validating openEHR JSON, JSON Schema vs OOJS

This page reports one measurement: validating openEHR Reference Model (RM) 1.0.2 data with the openEHR JSON Schema
and with an OOJS schema describing the same model, both in Java. It is a case study of one schema and three versions of
one JSON Schema validator. It is not a general comparison of the two languages.

The benchmark, the fixtures and the commands to reproduce it are in
[CaboLabs/openEHR-SDK, `benchmark/`](https://github.com/CaboLabs/openEHR-SDK/tree/master/benchmark).

## What was compared

| | JSON Schema | OOJS |
|---|---|---|
| Schema | `openehr_rm_1.0.2_all.json` from the openEHR SDK 2.7.12 | generated from it: same types, attributes and constraints |
| Validator | networknt json-schema-validator 1.0.73, 1.0.88 and 2.0.8 | the OOJS Java implementation, commit `39dc104` |
| Polymorphism | `if`/`then` dispatch on `_type`, with a fallback type where `_type` is omitted | `extends`, discriminator, and `assumedType` for the fallback ([spec §6.2.1](../spec/oojs-spec.md)) |

Data: 2,770 documents. 649 are instances produced by `ingen` from openEHR templates (175), a minimal document for every
attribute and type (413), and edge values of dates, times, durations and URIs (61). The other 2,121 are variants of them
with one change each (missing or unknown `_type`, missing attribute, wrong JSON type, ...); 302 of those changes
(a missing `_type` where the declared type has no subtypes, for example) leave the document valid.

## Do both give the same results?

Yes, for the 2,770 documents with networknt 1.0.73. With 1.0.88 and 2.0.8, 2,769 are identical; the other one has a `DV_URI` value `not a uri`, which those versions reject because they check the `uri-reference` format and OOJS has no equivalent pattern for it. Two results are the same when both validators report errors on the same nodes with the
same meaning. Getting there needed fixes in the openEHR JSON Schemas and serializer
(CaboLabs/openEHR-SDK#240, #241, #242, #244, #245, #246) and the addition of `assumedType` to OOJS.

## Schema size

| Schema | As is | Minified | Minified + gzip |
|---|---:|---:|---:|
| JSON Schema | 641.9 KiB | 157.6 KiB | 9.5 KiB |
| OOJS | 58.2 KiB | 32.0 KiB | 4.7 KiB |

## Validation time

Time to validate a whole set, parsed documents, lower is better, with the JMH error margin. Default JVM options (G1
collector). The JSON Schema validator is networknt in three versions: 1.0.73 is the one the openEHR SDK used until now,
1.0.88 is the last 1.0.x, and 2.0.8 is the one the SDK moves to.

| Set | Documents | JSON Schema 1.0.73 | JSON Schema 1.0.88 | JSON Schema 2.0.8 | OOJS | OOJS is faster than 2.0.8 by |
|---|---:|---:|---:|---:|---:|---:|
| Minimal valid documents | 413 | 46.3 ms ± 1.0 | 57.2 ms ± 1.3 | 13.4 ms ± 0.3 | 1.80 ms ± 0.36 | **7.4x** |
| Invalid documents | 1,819 | 473 ms ± 8 | 519 ms ± 16 | 118 ms ± 3 | 19.0 ms ± 0.7 | **6.2x** |
| Compositions (5.0 MiB) | 25 | 23.2 s ± 6.9 | 226 ms ± 5 | 52.7 ms ± 1.3 | 4.92 ms ± 0.20 | **11x** |
| Other generated documents (9.2 MiB) | 150 | 17.9 s ± 7.1 | 244 ms ± 11 | 63.2 ms ± 2.0 | 5.35 ms ± 0.11 | **12x** |

Starting from a JSON string (parsing included), OOJS is 2.3x to 4.2x faster than 2.0.8. Loading each schema and
validating a first document in a new JVM takes 498 ms ± 59 with JSON Schema 2.0.8 and about 300 to 340 ms with OOJS
(1.5x). With the Parallel collector the ratios against 2.0.8 are 6.2x to 10x from parsed documents and 2.1x to 3.9x from a
string.

OOJS became faster than in the first measurement of this case study (2026-12-17, commit `be671e5`: 1.7x to 3.9x against
2.0.8), because of changes in the Java implementation; the JSON Schema times are within 7% of that run.

### How to read it

- **Against the validator version the openEHR SDK uses after the upgrade (2.0.8), OOJS validates this schema 6x to 12x
  faster from parsed documents and 2x to 4x faster from a JSON string,** where parsing is a large share of the time.
- **The version of the JSON Schema validator matters a lot.** From 1.0.73 to 2.0.8, JSON Schema validation is 3.5x faster
  on small documents and about 440x on compositions. Against 1.0.73 OOJS is 25x faster on small documents and 4,700x on
  compositions; those ratios describe a defect of networknt 1.0.73 to 1.0.79, not JSON Schema validation in general.
- **The defect**: with this schema, validation time with networknt up to 1.0.79 doubles with each level of nesting of
  the polymorphic attributes, for documents of 1-2 KiB (fixed in 1.0.80). A valid document with 20 nested levels took
  17 s to 31 s with 1.0.73 (depending on the collector), 6.4 ms with 1.0.88 and 2.4 ms with 2.0.8; OOJS takes under 0.5 ms
  (median of 3 validations, not JMH).

## What this does not show

- It uses one JSON Schema validator, in three versions. Others may behave differently.
- The openEHR schemas dispatch polymorphism with `if`/`then`, not `oneOf`. This case study says nothing about `oneOf`.
- One machine, one JDK. Absolute times will differ elsewhere; compare the validators within a column.
- It does not cover the features of the languages one by one. The
  [feature-by-feature benchmark](benchmark-features.md) does, with `oneOf` and `if`/`then` variants of each schema.

## Environment

Measured on 2026-12-22 on a laptop: Intel Core i5-10210U (4 cores, 8 threads, 1.6 GHz base, up to 4.2 GHz), 15.3 GiB RAM,
Linux Mint 22.3 (kernel 6.8.0), `powersave` governor with turbo enabled, on AC power. OpenJDK 17.0.15 (BellSoft
Liberica), maximum heap 3.9 GiB, 8 GC threads, JMH 1.37 (4 warmup and 5 measurement iterations of 2 s, 2 forks),
Gradle 7.6.4.

During the 2.0.8 and 1.0.88 runs the load average had a median of about 1.5, the CPU a median of 3.0 GHz, the hottest sensor
reached 71 C at most, and swap use did not change. The run with 1.0.73 and G1 had a median load of 8.4 (garbage collection
of the validator itself).
