#!/usr/bin/env python3
"""Builds a Markdown report from the outputs of the benchmark.
Usage: python3 tools/report.py [result.json ...]  (needs build/sizes.tsv and build/verdicts.tsv from `compare`)
"""
import json, sys, os, csv, re, math
from collections import defaultdict

nat = lambda k: [int(t) if t.isdigit() else t for t in re.split(r'(\d+)', k)]

here = os.path.dirname(os.path.abspath(__file__))
build = os.path.join(here, "..", "build")
files = sys.argv[1:] or [os.path.join(build, "jmh-features.json")]

meta = {}
for d in sorted(os.listdir(os.path.join(here, "..", "cases")), key=nat):
    meta[d] = json.load(open(os.path.join(here, "..", "cases", d, "case.json")))

sizes = {}
for r in csv.DictReader(open(os.path.join(build, "sizes.tsv")), delimiter="\t"):
    sizes[(r["case"], r["variant"])] = (int(r["bytes"]), int(r["minified"]), int(r["gzip"]))

# times[case][(variant, validator)][kind] = (score, error) in microseconds for the whole set of documents
times = defaultdict(lambda: defaultdict(dict))
for r in (r for f in files for r in json.load(open(f))):
    c, v, e = r["params"]["config"].split("|")
    kind = r["benchmark"].split(".")[-1]
    err = r["primaryMetric"]["scoreError"]
    times[c][(v, e)][kind] = (r["primaryMetric"]["score"], err if isinstance(err, (int, float)) else float("nan"))

def fmt(t):
    s, e = t
    if s >= 1000:
        return f"{s/1000:.2f} ms"
    return f"{s:.1f} µs" if s >= 10 else f"{s:.2f} µs"

def pm(t):
    return f"{fmt(t)} ±{100*t[1]/t[0]:.0f}%"

out = []
out.append("| Case | Documents (valid / invalid) | Fastest JSON Schema | OOJS | OOJS vs fastest JSON Schema | OOJS vs networknt 2.0.8, oneOf |")
out.append("|---|---|---|---|---:|---:|")
detail = []
for c in sorted(times, key=nat):
    for kind, label in (("validDocuments", "valid"), ("invalidDocuments", "invalid")):
        pass
    row = []
    for kind in ("validDocuments", "invalidDocuments"):
        js = {k: v[kind] for k, v in times[c].items() if k[0] != "oojs" and kind in v}
        best_k = min(js, key=lambda k: js[k][0])
        oo = times[c][("oojs", "OOJS Java")][kind]
        nn = times[c].get(("json-schema", "networknt 2.0.8"), {}).get(kind)
        row.append((best_k, js[best_k], oo, nn))
    v, i = row
    def ratio(a, b):  # how many times faster is OOJS than a
        r = a[0] / b[0]
        return f"{r:.1f}x faster" if r >= 1 else f"{1/r:.1f}x slower"
    out.append(f"| {c} | {meta[c]['title']} | " +
               f"{pm(v[1])} ({v[0][1].split()[0]}, {v[0][0]}) / {pm(i[1])} ({i[0][1].split()[0]}, {i[0][0]}) | " +
               f"{pm(v[2])} / {pm(i[2])} | {ratio(v[1], v[2])} / {ratio(i[1], i[2])} | " +
               (f"{ratio(v[3], v[2])} / {ratio(i[3], i[2])} |" if v[3] and i[3] else "|"))
    # detail table
    detail.append(f"\n#### {c}: {meta[c]['title']}\n")
    detail.append("| Schema | Validator | Valid documents | Invalid documents |")
    detail.append("|---|---|---:|---:|")
    for (var, eng), t in sorted(times[c].items(), key=lambda kv: (kv[0][0] == "oojs", kv[0])):
        detail.append(f"| {var} | {eng} | {pm(t['validDocuments'])} | {pm(t['invalidDocuments'])} |")

sz = ["| Case | JSON Schema (as is / minified / gzip) | JSON Schema, if/then | OOJS (as is / minified / gzip) | OOJS minified is |", "|---|---|---|---|---:|"]
for c in sorted(meta, key=nat):
    a = sizes[(c, "json-schema")]
    b = sizes.get((c, "json-schema-ifthen"))
    o = sizes[(c, "oojs")]
    f3 = lambda t: f"{t[0]:,} / {t[1]:,} / {t[2]:,} B"
    ratio = o[1] / a[1]
    sz.append(f"| {c} | {f3(a)} | {f3(b) if b else ''} | {f3(o)} | {100*ratio:.0f}% of JSON Schema's |")

# One validator for all the cases: geometric mean of the time of each case relative to networknt 2.0.8, taking
# for each validator its faster schema form. Cases marked "micro" are not included.
base = "networknt 2.0.8"
main = [c for c in times if not meta[c].get("micro")]
validators = sorted({e for c in main for _, e in times[c]}, key=lambda e: (e.startswith("OOJS"), e))
gm = lambda a: math.exp(sum(map(math.log, a)) / len(a))
kinds = ("validDocuments", "invalidDocuments")
avg = ["| Validator | Valid documents | Invalid documents | All |", "|---|---:|---:|---:|"]
if base in validators:
    best = lambda c, e, k: min(t[k][0] for (_, name), t in times[c].items() if name == e)
    for e in validators:
        r = [[best(c, e, k) / best(c, base, k) for c in main] for k in kinds]
        avg.append(f"| {e} | {gm(r[0]):.2f} | {gm(r[1]):.2f} | {gm(r[0] + r[1]):.2f} |")
    print(f"### Average over {len(main)} cases\n")
    print(f"Time relative to {base} (geometric mean, lower is faster).\n")
    print("\n".join(avg) + "\n")

print("### Size of the schemas (bytes)\n")
print("\n".join(sz))
print("\n### Validation time, per case\n")
print("Time to validate all the valid documents of the case / all the invalid ones, once each (JMH average time, ±99.9% interval).\n")
print("\n".join(out))
print("\n### Validation time, every validator and schema\n")
print("\n".join(detail))
