#!/usr/bin/env python3
"""Writes the cases of the benchmark into ../cases.

Every case has: case.json (title, what it covers, root type), json-schema.json (draft-07), oojs.json,
valid.json (documents that must pass) and invalid.json (documents that must fail, with the node where the error is).
Cases with polymorphism also have json-schema.ifthen.json (the same schema with if/then/else instead of oneOf).
Run: python3 tools/gen_cases.py
"""
import json, os, shutil, sys

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "cases")
D7 = "http://json-schema.org/draft-07/schema#"


def write(case, name, data):
    d = os.path.join(OUT, case)
    os.makedirs(d, exist_ok=True)
    with open(os.path.join(d, name), "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def oojs(case, types):
    return {"$oojs": "1.0", "$id": f"https://example.org/benchmark/{case}", "$version": "1.0.0",
            "discriminator": "_type", "types": types}


def js(defs=None, root=None, **top):
    s = {"$schema": D7}
    s.update(root if root else top)
    if defs:
        s["definitions"] = defs
    return s


def ref(n):
    return {"$ref": f"#/definitions/{n}"}


def obj(props, required=(), **extra):
    o = {"type": "object", "properties": props}
    if required:
        o["required"] = list(required)
    o["additionalProperties"] = False
    o.update(extra)
    return o


def case(name, title, covers, root, js_schema, oojs_types, valid, invalid, js_ifthen=None, note=None):
    d = os.path.join(OUT, name)
    shutil.rmtree(d, ignore_errors=True)
    meta = {"title": title, "covers": covers, "root": root}
    if note:
        meta["note"] = note
    write(name, "case.json", meta)
    write(name, "json-schema.json", js_schema)
    if js_ifthen:
        write(name, "json-schema.ifthen.json", js_ifthen)
    write(name, "oojs.json", oojs(name, oojs_types))
    write(name, "valid.json", valid)
    write(name, "invalid.json", [{"doc": doc, "at": at, "why": why} for doc, at, why in invalid])


# ---------------------------------------------------------------- 01 primitives
case("01-primitives", "Primitive attributes", ["string", "integer", "number", "boolean", "required", "closed world"], "Record",
     js(root=obj({"name": {"type": "string"}, "age": {"type": "integer"}, "height": {"type": "number"},
                  "active": {"type": "boolean"}}, ["name", "age"])),
     {"Record": {"properties": {"name": {"type": "string"}, "age": {"type": "integer"}, "height": {"type": "number"},
                                "active": {"type": "boolean"}}, "required": ["name", "age"]}},
     [{"name": "Ana", "age": 31}, {"name": "Ben", "age": 40, "height": 1.82, "active": True},
      {"name": "Cy", "age": 0, "height": 2, "active": False}],
     [({"age": 31}, "/name", "required property missing"),
      ({"name": "Ana", "age": "31"}, "/age", "integer given as string"),
      ({"name": "Ana", "age": 3.5}, "/age", "number with fraction where integer is expected"),
      ({"name": "Ana", "age": 31, "height": "tall"}, "/height", "number given as string"),
      ({"name": "Ana", "age": 31, "active": "yes"}, "/active", "boolean given as string"),
      ({"name": "Ana", "age": 31, "extra": 1}, "/extra", "property not in the schema"),
      ({"name": 7, "age": 31}, "/name", "string given as number")])

# ---------------------------------------------------------------- 02 strings
S = {"username": {"type": "string", "minLength": 3, "maxLength": 12, "pattern": "^[a-z][a-z0-9_]*$"},
     "role": {"type": "string", "enum": ["admin", "user", "guest"]},
     "bio": {"type": "string", "maxLength": 20}}
case("02-string-constraints", "String constraints", ["minLength", "maxLength", "pattern", "enum"], "Account",
     js(root=obj(S, ["username", "role"])), {"Account": {"properties": S, "required": ["username", "role"]}},
     [{"username": "ana_01", "role": "admin"}, {"username": "ben", "role": "user", "bio": "Writes code."},
      {"username": "z" * 12, "role": "guest"}],
     [({"username": "ab", "role": "user"}, "/username", "shorter than minLength"),
      ({"username": "a" * 13, "role": "user"}, "/username", "longer than maxLength"),
      ({"username": "9lives", "role": "user"}, "/username", "does not match the pattern"),
      ({"username": "ana", "role": "root"}, "/role", "not in the enum"),
      ({"username": "ana", "role": "user", "bio": "x" * 21}, "/bio", "longer than maxLength")])

# ---------------------------------------------------------------- 03 numbers
N = {"count": {"type": "integer", "minimum": 0, "maximum": 100},
     "ratio": {"type": "number", "exclusiveMinimum": 0, "exclusiveMaximum": 1},
     "step": {"type": "integer", "multipleOf": 5},
     "level": {"type": "number", "enum": [0.5, 1, 1.5]}}
case("03-number-constraints", "Number constraints", ["minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf", "number enum"], "Measure",
     js(root=obj(N, ["count"])), {"Measure": {"properties": N, "required": ["count"]}},
     [{"count": 0}, {"count": 100, "ratio": 0.5, "step": 15, "level": 1.5}, {"count": 42, "ratio": 0.999, "step": -10}],
     [({"count": -1}, "/count", "below minimum"), ({"count": 101}, "/count", "above maximum"),
      ({"count": 1, "ratio": 0}, "/ratio", "not above exclusiveMinimum"),
      ({"count": 1, "ratio": 1}, "/ratio", "not below exclusiveMaximum"),
      ({"count": 1, "step": 12}, "/step", "not a multiple"), ({"count": 1, "level": 2}, "/level", "not in the enum")])

# ---------------------------------------------------------------- 04 arrays of primitives
A = {"tags": {"type": "array", "items": {"type": "string", "minLength": 1}, "minItems": 1, "maxItems": 5, "uniqueItems": True},
     "scores": {"type": "array", "items": {"type": "integer", "minimum": 0}}}
case("04-arrays-of-primitives", "Arrays of primitives", ["items", "minItems", "maxItems", "uniqueItems", "constraints on items"], "Post",
     js(root=obj(A, ["tags"])), {"Post": {"properties": A, "required": ["tags"]}},
     [{"tags": ["a"]}, {"tags": ["a", "b", "c", "d", "e"], "scores": [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]},
      {"tags": ["x"], "scores": list(range(200))}],
     [({"tags": []}, "/tags", "fewer items than minItems"), ({"tags": list("abcdef")}, "/tags", "more items than maxItems"),
      ({"tags": ["a", "a"]}, "/tags", "duplicate items"), ({"tags": ["a", ""]}, "/tags/1", "item shorter than minLength"),
      ({"tags": ["a"], "scores": [1, -2]}, "/scores/1", "item below minimum"),
      ({"tags": ["a"], "scores": [1, "2"]}, "/scores/1", "item of the wrong type"),
      ({"tags": "a"}, "/tags", "not an array")])

# ---------------------------------------------------------------- 05 embedded documents
addr = {"street": {"type": "string"}, "city": {"type": "string"}, "zip": {"type": "string", "pattern": "^[0-9]{5}$"}}
cust_js = {"name": {"type": "string", "minLength": 1}, "address": ref("Address")}
order_js = {"id": {"type": "string"}, "customer": ref("Customer"), "shipping": ref("Address")}
addr_doc = {"street": "Main 1", "city": "Lima", "zip": "15001"}
case("05-embedded-documents", "Embedded documents", ["has-one embedded object", "optional embedded object", "nested required"], "Order",
     js({"Address": obj(addr, ["street", "city"]), "Customer": obj(cust_js, ["name", "address"])},
        obj(order_js, ["id", "customer"])),
     {"Address": {"properties": addr, "required": ["street", "city"]},
      "Customer": {"properties": {"name": {"type": "string", "minLength": 1}, "address": {"type": "Address"}}, "required": ["name", "address"]},
      "Order": {"properties": {"id": {"type": "string"}, "customer": {"type": "Customer"}, "shipping": {"type": "Address"}}, "required": ["id", "customer"]}},
     [{"id": "o1", "customer": {"name": "Ana", "address": addr_doc}},
      {"id": "o2", "customer": {"name": "Ben", "address": addr_doc}, "shipping": {"street": "Dock 9", "city": "Cusco"}}],
     [({"id": "o1"}, "/customer", "required embedded object missing"),
      ({"id": "o1", "customer": {"name": "Ana"}}, "/customer/address", "required property of the embedded object missing"),
      ({"id": "o1", "customer": {"name": "", "address": addr_doc}}, "/customer/name", "empty name"),
      ({"id": "o1", "customer": {"name": "Ana", "address": {"street": "S", "city": "C", "zip": "1"}}}, "/customer/address/zip", "zip does not match"),
      ({"id": "o1", "customer": {"name": "Ana", "address": addr_doc}, "shipping": "here"}, "/shipping", "string where an object is expected"),
      ({"id": "o1", "customer": {"name": "Ana", "address": dict(addr_doc, floor=2)}}, "/customer/address/floor", "property not in the schema")])

# ---------------------------------------------------------------- 06 arrays of documents
line = {"sku": {"type": "string"}, "qty": {"type": "integer", "minimum": 1}, "price": {"type": "number", "minimum": 0}}
lines = lambda n: [{"sku": f"SKU-{i}", "qty": 1 + i % 5, "price": 9.99 + i} for i in range(n)]
bad = lines(10)
bad[7] = {"sku": "SKU-7", "qty": 0, "price": 1}
case("06-arrays-of-documents", "Arrays of embedded documents", ["has-many embedded objects", "minItems on documents", "errors inside items"], "Invoice",
     js({"Line": obj(line, ["sku", "qty"])},
        obj({"number": {"type": "string"}, "lines": {"type": "array", "items": ref("Line"), "minItems": 1}}, ["number", "lines"])),
     {"Line": {"properties": line, "required": ["sku", "qty"]},
      "Invoice": {"properties": {"number": {"type": "string"}, "lines": {"type": "array", "items": {"type": "Line"}, "minItems": 1}}, "required": ["number", "lines"]}},
     [{"number": "A-1", "lines": lines(3)}, {"number": "A-2", "lines": lines(10)}, {"number": "A-3", "lines": lines(100)}],
     [({"number": "A-1", "lines": []}, "/lines", "fewer items than minItems"),
      ({"number": "A-1", "lines": bad}, "/lines/7/qty", "item with qty below minimum"),
      ({"number": "A-1", "lines": [{"sku": "x"}]}, "/lines/0/qty", "item with a required property missing"),
      ({"number": "A-1", "lines": ["x"]}, "/lines/0", "item that is not an object"),
      ({"number": "A-1", "lines": [dict(lines(1)[0], note="n")]}, "/lines/0/note", "item with a property not in the schema")])

# ---------------------------------------------------------------- 07 nesting depth
def chain(n, leaf="end"):
    d = {"name": leaf}
    for i in range(n):
        d = {"name": f"n{n - i}", "child": d}
    return d

def broken(n):
    d = chain(n)
    p = d
    for _ in range(n - 1):
        p = p["child"]
    p["child"] = {"name": 5}
    return d

node = {"name": {"type": "string"}, "child": ref("Node")}
case("07-nesting-depth", "Recursive nesting, valid documents of 5, 10, 20 and 40 levels", ["recursive type", "depth"], "Node",
     js({"Node": obj(node, ["name"])}, ref("Node")),
     {"Node": {"properties": {"name": {"type": "string"}, "child": {"type": "Node"}}, "required": ["name"]}},
     [chain(5), chain(10), chain(20), chain(40)],
     [(broken(10), "/" + "/".join(["child"] * 10) + "/name", "wrong type at the last level"),
      (dict(chain(20), extra=1), "/extra", "property not in the schema at the root")])

# ---------------------------------------------------------------- 08 large arrays
item = {"id": {"type": "integer"}, "label": {"type": "string"}}
items = lambda n: [{"id": i, "label": f"item {i}"} for i in range(n)]
bad_items = items(1000)
del bad_items[500]["id"]
case("08-large-arrays", "Arrays of 100 and 1,000 documents", ["array scaling"], "Batch",
     js({"Item": obj(item, ["id"])}, obj({"items": {"type": "array", "items": ref("Item")}}, ["items"])),
     {"Item": {"properties": item, "required": ["id"]},
      "Batch": {"properties": {"items": {"type": "array", "items": {"type": "Item"}}}, "required": ["items"]}},
     [{"items": items(100)}, {"items": items(1000)}],
     [({"items": bad_items}, "/items/500/id", "one item of 1,000 without its required id")])

# ---------------------------------------------------------------- 09 inheritance
ent = {"id": {"type": "string", "minLength": 1}, "created": {"type": "string"}}
party = {"displayName": {"type": "string"}}
person = {"givenName": {"type": "string"}, "birthYear": {"type": "integer", "minimum": 1900}}
person_all = {**ent, **party, **person}
case("09-inheritance", "Inheritance, three levels", ["extends", "inherited properties", "inherited required", "abstract types"], "Person",
     js(root=obj(person_all, ["id", "displayName", "givenName"])),
     {"Entity": {"abstract": True, "properties": ent, "required": ["id"]},
      "Party": {"abstract": True, "extends": "Entity", "properties": party, "required": ["displayName"]},
      "Person": {"extends": "Party", "properties": person, "required": ["givenName"]}},
     [{"id": "p1", "displayName": "Ana Q", "givenName": "Ana"},
      {"id": "p2", "displayName": "Ben R", "givenName": "Ben", "created": "2026-01-01", "birthYear": 1980}],
     [({"displayName": "Ana", "givenName": "Ana"}, "/id", "property required by the grandparent missing"),
      ({"id": "p1", "givenName": "Ana"}, "/displayName", "property required by the parent missing"),
      ({"id": "p1", "displayName": "A"}, "/givenName", "own required property missing"),
      ({"id": "", "displayName": "A", "givenName": "Ana"}, "/id", "inherited constraint: minLength"),
      ({"id": "p1", "displayName": "A", "givenName": "Ana", "birthYear": 1800}, "/birthYear", "own constraint: minimum"),
      ({"id": "p1", "displayName": "A", "givenName": "Ana", "extra": 1}, "/extra", "property not in the schema")])

# ---------------------------------------------------------------- 10 and 11 polymorphism
def shapes_case(name, title, n, covers):
    # n subtypes T0..T{n-1}, each with a label and two own numeric properties
    names = [f"T{i}" for i in range(n)] if n else ["Circle", "Rectangle", "Triangle"]
    own = {}
    for t in names:
        if n:
            own[t] = {"a": {"type": "number", "exclusiveMinimum": 0}, "b": {"type": "number"}}
        else:
            own[t] = {"Circle": {"radius": {"type": "number", "exclusiveMinimum": 0}},
                      "Rectangle": {"width": {"type": "number", "exclusiveMinimum": 0}, "height": {"type": "number", "exclusiveMinimum": 0}},
                      "Triangle": {"a": {"type": "number", "exclusiveMinimum": 0}, "b": {"type": "number", "exclusiveMinimum": 0}, "c": {"type": "number", "exclusiveMinimum": 0}}}[t]
    req = {t: (["a"] if n else list(own[t])) for t in names}
    label = {"label": {"type": "string"}}
    defs = {t: obj({"_type": {"const": t}, **label, **own[t]}, ["_type"] + req[t]) for t in names}
    one = {"oneOf": [ref(t) for t in names]}
    chain_ = False
    for t in reversed(names):
        chain_ = {"if": {"properties": {"_type": {"const": t}}, "required": ["_type"]}, "then": ref(t), "else": chain_}
    top = lambda shape: obj({"title": {"type": "string"}, "shapes": {"type": "array", "items": shape}}, ["shapes"])
    types = {"Shape": {"abstract": True, "properties": label}}
    for t in names:
        types[t] = {"extends": "Shape", "properties": own[t], "required": req[t]}
    types["Drawing"] = {"properties": {"title": {"type": "string"}, "shapes": {"type": "array", "items": {"type": "Shape"}}}, "required": ["shapes"]}

    def sample(t, i):
        d = {"_type": t, "label": f"s{i}"}
        for k in req[t]:
            d[k] = 1.5 + i
        return d

    docs = [{"shapes": [sample(names[i % len(names)], i) for i in range(len(names) * 2 if n else 6)]},
            {"title": "last type only", "shapes": [sample(names[-1], i) for i in range(10)]}]
    last = names[-1]
    inv = [({"shapes": [sample(names[0], 0), {"_type": "Hexagon", "side": 1}]}, "/shapes/1", "unknown type"),
           ({"shapes": [sample(names[0], 0), {"label": "no type"}]}, "/shapes/1", "type missing on a polymorphic item"),
           ({"shapes": [dict(sample(last, 0), **{req[last][0]: -1})]}, f"/shapes/0/{req[last][0]}", "constraint of the last subtype broken"),
           ({"shapes": [dict(sample(names[0], 0), extra=1)]}, "/shapes/0/extra", "property not in the subtype")]
    case(name, title, covers, "Drawing", js(defs, top(one)), types, docs, inv, js(defs, top(chain_)))


shapes_case("10-polymorphism", "Polymorphism with a discriminator, 3 subtypes", 0, ["abstract supertype", "discriminator", "oneOf and if/then/else variants"])
for n in (5, 20, 50):
    shapes_case(f"11-polymorphism-{n}-subtypes", f"Polymorphism with a discriminator, {n} subtypes", n,
                ["discriminator", "number of subtypes", "oneOf and if/then/else variants"])

# ---------------------------------------------------------------- 12 assumed type
text = {"value": {"type": "string"}}
coded = {"value": {"type": "string"}, "code": {"type": "string"}, "system": {"type": "string"}}
text_js = obj({"_type": {"const": "Text"}, **text}, ["value"])
coded_js = obj({"_type": {"const": "CodedText"}, **coded}, ["_type", "value", "code"])
fb = lambda: {"allOf": [
    {"if": {"not": {"required": ["_type"]}}, "then": ref("Text")},
    {"if": {"required": ["_type"], "properties": {"_type": {"const": "Text"}}}, "then": ref("Text")},
    {"if": {"required": ["_type"], "properties": {"_type": {"const": "CodedText"}}}, "then": ref("CodedText")},
    {"if": {"required": ["_type"], "properties": {"_type": {"not": {"enum": ["Text", "CodedText"]}}}}, "then": False}]}
doc_js = lambda p: obj({"title": p, "tags": {"type": "array", "items": p}}, ["title"])
case("12-assumed-type", "A value whose type may be omitted (OOJS assumedType, JSON Schema fallback)", ["assumedType", "discriminator absent", "discriminator present"], "Doc",
     js({"Text": text_js, "CodedText": coded_js}, doc_js({"oneOf": [ref("Text"), ref("CodedText")]})),
     {"Text": {"properties": text, "required": ["value"]},
      "CodedText": {"extends": "Text", "properties": {"code": {"type": "string"}, "system": {"type": "string"}}, "required": ["code"]},
      "Doc": {"properties": {"title": {"type": "Text", "assumedType": "Text"},
                             "tags": {"type": "array", "items": {"type": "Text", "assumedType": "Text"}}}, "required": ["title"]}},
     [{"title": {"value": "plain"}}, {"title": {"_type": "Text", "value": "typed"}},
      {"title": {"_type": "CodedText", "value": "coded", "code": "C1"}, "tags": [{"value": "a"}, {"_type": "CodedText", "value": "b", "code": "C2"}, {"value": "c"}]}],
     [({"title": {"value": 5}}, "/title/value", "wrong type, no discriminator"),
      ({"title": {"_type": "CodedText", "value": "x"}}, "/title/code", "required property of the subtype missing"),
      ({"title": {"_type": "Other", "value": "x"}}, "/title", "unknown type"),
      ({"title": {"value": "x", "code": "C1"}}, "/title/code", "subtype property without the discriminator"),
      ({"title": {"value": "ok"}, "tags": [{"value": "a"}, {"value": 1}]}, "/tags/1/value", "wrong type in an array item")],
     js({"Text": text_js, "CodedText": coded_js}, doc_js(fb())))

# ---------------------------------------------------------------- 13 id references
case("13-id-references", "References by id", ["refType", "array of ids"], "Order",
     js(root=obj({"id": {"type": "string"}, "customerId": {"type": "string", "minLength": 1},
                  "itemIds": {"type": "array", "items": {"type": "string"}, "uniqueItems": True}}, ["id", "customerId"])),
     {"Customer": {"properties": {"name": {"type": "string"}}},
      "Item": {"properties": {"name": {"type": "string"}}},
      "Order": {"properties": {"id": {"type": "string"}, "customerId": {"refType": "Customer", "minLength": 1},
                               "itemIds": {"type": "array", "items": {"refType": "Item"}, "uniqueItems": True}}, "required": ["id", "customerId"]}},
     [{"id": "o1", "customerId": "c1"}, {"id": "o2", "customerId": "c2", "itemIds": [f"i{k}" for k in range(20)]}],
     [({"id": "o1", "customerId": 7}, "/customerId", "id given as number"), ({"id": "o1", "customerId": ""}, "/customerId", "empty id"),
      ({"id": "o1"}, "/customerId", "required reference missing"),
      ({"id": "o1", "customerId": "c", "itemIds": ["a", "a"]}, "/itemIds", "duplicate ids"),
      ({"id": "o1", "customerId": "c", "itemIds": ["a", 2]}, "/itemIds/1", "id of the wrong type")],
     note="The OOJS refType names the type the id points to. JSON Schema cannot express that, it is a string.")
# ---------------------------------------------------------------- 14 uniqueItems by kind of item (#33)
def unique_case(kind, items_schema, values):
    arr = {"type": "array", "items": items_schema, "uniqueItems": True}
    obj_items = items_schema["type"] == "object"
    js_items = obj({"k": {"type": "integer"}, "v": {"type": "string"}}, ["k"]) if obj_items else items_schema
    types = {"Set": {"properties": {"values": {"type": "array", "uniqueItems": True,
                     "items": {"type": "Pair"} if obj_items else items_schema}}, "required": ["values"]}}
    if obj_items:
        types["Pair"] = {"properties": {"k": {"type": "integer"}, "v": {"type": "string"}}, "required": ["k"]}
    name = f"14-unique-{kind}"
    case(name, f"uniqueItems on {kind}", ["uniqueItems"], "Set",
         js(root=obj({"values": dict(arr, items=js_items)}, ["values"])), types,
         [{"values": values[:5]}, {"values": values}],
         [({"values": values + values[:1]}, "/values", "duplicate item at the end")])
    path = os.path.join(OUT, name, "case.json")
    with open(path) as f:
        meta = json.load(f)
    meta["micro"] = True  # measures one keyword: reported, but not part of the summary
    write(name, "case.json", meta)


unique_case("integers", {"type": "integer"}, [i * 7 for i in range(50)])
unique_case("decimals", {"type": "number"}, [i + 0.25 for i in range(50)])
unique_case("mixed-numbers", {"type": "number"}, [i if i % 2 else i + 0.5 for i in range(50)])
unique_case("objects", {"type": "object"}, [{"k": i, "v": f"v{i}"} for i in range(20)])

print("cases written to", os.path.normpath(OUT))
