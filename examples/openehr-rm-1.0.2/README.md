# OOJS schema of the openEHR Reference Model, release 1.0.2

One OOJS schema for the openEHR RM **release 1.0.2**, in eight packages (one file each): `support` (identification),
`data_types`, `data_structures`, `common`, `ehr`, `demographic`, `ehr_extract` and `integration`. It has 152 types, with
its own identity (`$id` `https://cabolabs.com/openehr/oojs/rm/1.0.2`, `$version` `1.0.0`), and is independent of the
schemas of any other RM release. Load it from any of its files, for example `support.oojs.json`.

The version of the schema is the RM **release**. It is the same for all the packages: the revision numbers of the
components of the specification (for example the BASE types) are not releases.

It was written from the specification at the tag `Release-1.0.2` of `openEHR/specifications-RM` (the class tables of
`docs/UML/classes`), class by class. Where that text is wrong, or is deliberately not followed, this file says so.
The same schema for the next releases (1.0.3, 1.0.4, ...) will be separate schemas.

## Property redefinitions

The RM redefines properties of its classes, and the schema declares them with `redefines` (spec
[§6.5](../../spec/oojs-spec.md)). `Any`, the top type of the RM, is declared as an ordinary type of the `support`
package, and the types without a supertype extend it.

| Class | Property | Inherited | Redefined as |
|---|---|---|---|
| `LOCATABLE_REF` | `id` | `OBJECT_REF.id: OBJECT_ID` | `UID_BASED_ID`, required |
| `EXTRACT_REQUEST`, `EXTRACT_ACTION_REQUEST`, `EXTRACT_CONTENT_ITEM` | `uid` | `LOCATABLE.uid: UID_BASED_ID`, optional | `HIER_OBJECT_ID`, required |
| `GENERIC_CONTENT_ITEM` | `item` | `EXTRACT_CONTENT_ITEM.item: Any` | `LOCATABLE` |
| `OPENEHR_CONTENT_ITEM` | `item` | `EXTRACT_CONTENT_ITEM.item: Any` | `X_VERSIONED_OBJECT` |

Two redefinitions of the specification are **not** written as redefinitions:

- `DV_AMOUNT.accuracy` redefines `DV_QUANTIFIED.accuracy: Any` as `Real`, and a primitive cannot redefine a type of the
  hierarchy (spec Appendix D.4). `DV_QUANTIFIED` has no `accuracy`, and `DV_AMOUNT` declares `accuracy` as a `number`.
- `DV_ABSOLUTE_QUANTITY.accuracy` (`DV_AMOUNT`) is declared plainly for the same reason: there is no inherited
  property to redefine.

## Where the schema does not follow the text of the 1.0.2 specification

The md/html specification of 1.0.2 was migrated from the PDF documents and has errors, which later releases fixed. The
openEHR SDK uses the corrected semantics for them, and so does this schema. Each change is a decision, recorded here so
that it is not discussed again.

| Specification 1.0.2 says | The schema has | Why |
|---|---|---|
| `OBJECT_REF.id_namespace` | `namespace` | `namespace` is the correct attribute. The text is wrong in 1.0.2 and 1.0.3, and fixed in 1.0.4. |
| `ACTOR.languages` required (1..1 in the table) | optional list, 1 item or more if present | The table is wrong (the model says 1..\*), and 1.0.4 makes it 0..\*, which is correct: it does not force a value that most actors do not have. The schema accepts what 1.0.4 accepts. |
| `ACTOR.roles` required (1..1 in the table) | optional list, 1 item or more if present | 1.0.4 makes it 0..\*. Real actors with no roles would need a dummy one. |
| `PARTY.identities` required (1..1 in the table) | optional list, 1 item or more if present | A deliberate deviation from the specification: parties without identities are accepted. |
| `PARTY.uid` redefined as `HIER_OBJECT_ID`, required | not redefined: `uid` is `UID_BASED_ID` and optional, as in `LOCATABLE` | The top-level locatable objects have an `OBJECT_VERSION_ID` as `uid`, so the redefinition goes against common use. It was removed in 1.0.4. |
| `ITEM_TABLE.rows`: one `CLUSTER` | a list of `CLUSTER` | The table is wrong, probably because the PDF migration took the *existence* of the attribute instead of its *cardinality*. The encoding rules of `ITEM_TABLE` in the same specification (data structures, 4.2.3) say that each row is a `CLUSTER`, and 1.0.3 fixes the table to `List<CLUSTER>`. |
| `ELEMENT.null_flavor` | `null_flavour` | A typo in the table: the invariants of the same class, and 1.0.4, use `null_flavour`. |
| `TRANSLATION_DETAILS.accreditaton` | `accreditation` | A typo, still present in the 1.0.4 table. |
| `DV_IDENTIFIER.issuer`, `assigner`, `type` 1..1 | optional | 1.0.4 makes them 0..1. |
| `DV_MULTIMEDIA.integrity_check_algorithm`: `List<CODE_PHRASE>` | one `CODE_PHRASE` | 1.0.4 has `CODE_PHRASE`. |
| `DV_MULTIMEDIA.size` is a function (`DV_ENCAPSULATED.size` is abstract and `DV_MULTIMEDIA` effects it) | a required `integer` attribute | An implementation design decision, not a bug of the text: the implementation stores the size instead of computing it from `data` each time, and serializes it. The attribute is the one that 1.0.3 (SPECRM-44), 1.0.4 and 1.1.0 define, 1..1. |
| `RESOURCE_DESCRIPTION.original_namespace`, `original_publisher`, `custodian_namespace`, `custodian_organisation`, `copyright`, `licence` | not declared | Removed from the class in 1.0.4. |
| `MESSAGE_CONTENT` has no supertype in its class table | extends `LOCATABLE` | The amendment record of the same specification (CR-000003, CR-000004) says that it inherits from `LOCATABLE`. |

## What the schema cannot say

- **Maps.** `Hash<String, String>` attributes have no kind of property in OOJS and are not declared: `original_author`,
  `ip_acknowledgements`, `references`, `conversion_details` and `other_details` of `RESOURCE_DESCRIPTION`,
  `original_resource_uri` and `other_details` of `RESOURCE_DESCRIPTION_ITEM`, `author` and `other_details` of
  `TRANSLATION_DETAILS`. A document that has them is rejected as having an additional property.
- **Generic parameters.** `DV_INTERVAL<DV_DATE>`, `HISTORY<ITEM_STRUCTURE>` and similar are declared as `DV_INTERVAL`
  and `HISTORY`. The type of the bounds of a `DV_INTERVAL` is `DV_ORDERED`, and that of the `data` of an
  `ORIGINAL_VERSION` is `LOCATABLE`.
- **Back references.** `RESOURCE_DESCRIPTION.parent_resource` is not data and is not declared.
- **Primitive types of the RM.** `TERMINOLOGY_CODE` ("logically primitive" in the specification) and the ISO 8601 types
  are strings, and `Byte` is a string (base64).
- **Conditional requirements.** `archetype_details` is mandatory in an archetype root, which depends on the value of
  `archetype_node_id`. The schema leaves it optional.
- **Identifier formats.** The formats of `HIER_OBJECT_ID`, `OBJECT_VERSION_ID` and the other identifiers are described
  in prose in the specification and are not validated.

The `pattern` of the ISO 8601 values (dates, times, date-times and durations) is not in the specification: it was taken
from the JSON Schema of the openEHR SDK.

## Polymorphism

A property whose declared type is concrete and has subtypes (for example `name: DV_TEXT`, which has `DV_CODED_TEXT`)
declares `assumedType` with its own type, so that a value without `_type` is a value of the declared type (spec
[§6.2.1](../../spec/oojs-spec.md)). This is how openEHR JSON is produced.

## Comparison with the JSON Schema of the SDK

The schema was run against the 2,770 documents of the SDK benchmark (CaboLabs/openEHR-SDK, branch
`oojs_validation_benchmark`) together with the JSON Schema `openehr_rm_1.0.2_all.json` of the SDK 2.7.12, with networknt
2.0.8. Two results are the same when both validators report errors on the same nodes with the same meaning.

2,718 documents give the same result, including all 175 documents generated from templates (`ingen`). The other 52 are
listed here, because the specification of 1.0.2 has bugs and a difference can be in either side.

**Same verdict, different errors (21).** Both reject the document, and OOJS reports one error more.

| Cause | Documents |
|---|---:|
| `CONTACT.addresses` is required in the specification (1..1, also in 1.0.4), so OOJS reports it missing in a document that the JSON Schema rejects for another reason | 21 |

**Different verdict, only OOJS rejects (11).**

| Cause | Documents |
|---|---:|
| `CONTACT.addresses` is required in the specification (1..1, also in 1.0.4) and optional in the JSON Schema | 11 |

**Different verdict, only the JSON Schema rejects (20).**

| Cause | Documents |
|---|---:|
| `archetype_details` required by the JSON Schema; in the specification it depends on `archetype_node_id` (archetype roots only) | 7 |
| `uid` required for parties by the JSON Schema, optional here (see `PARTY.uid`) | 5 |
| `PARTY.identities` required by the JSON Schema, optional here | 4 |
| Formats of identifiers (`HIER_OBJECT_ID`, `OBJECT_VERSION_ID`) and of `DV_URI` values, not validated here | 3 |
| `ACTIVITY.action_archetype_id` required by the JSON Schema, 0..1 in the specification | 1 |
