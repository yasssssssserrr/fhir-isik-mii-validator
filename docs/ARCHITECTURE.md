# Architecture

A small Spring Boot service that validates FHIR R4 resources against the German ISiK (gematik) and Medizininformatik-Initiative (MII Kerndatensatz) profiles with the HAPI FHIR instance validator, and returns a grouped, readable report.

## Scope

In scope:

- One JSON resource per request, validated against the profiles it declares in `meta.profile`, or against canonical URLs given in the request.
- A JSON report (`valid`, counts per severity, issues with path, message, severity and the profile that raised them) and a single-page UI that renders it.
- Pinned, vendored profile packages, so the service starts and validates offline.

Out of scope: XML input, a FHIR server, persistence, authentication, a CLI (the REST endpoint is scriptable with `curl`), and terminology validation against LOINC, SNOMED CT, ICD-10-GM and OPS (see [Limits](#limits)).

## Flow

```mermaid
flowchart LR
    Client["curl / UI"] -->|"POST /api/validate (JSON)"| Ctl[ValidationController]
    Ctl --> PV[ProfileValidator]
    PV -->|"1. parse with Jackson:<br/>resourceType, id, meta.profile"| PV
    PV -->|"2. validateWithResult(raw JSON)"| HAPI["HAPI FhirValidator<br/>FhirInstanceValidator"]
    HAPI --> Chain["ValidationSupportChain<br/>NpmPackageValidationSupport (vendored .tgz)<br/>DefaultProfileValidationSupport (R4 core)<br/>CommonCodeSystems + InMemory terminology<br/>SnapshotGenerating"]
    HAPI -->|SingleValidationMessage| PV
    PV -->|"3. Report"| Ctl
```

`ProfileValidator` is the only class that knows HAPI. It builds the validation support chain once at startup and is shared by all requests.

## Decisions

**Packages are pinned and vendored.** The profile packages were checked against the registry (packages.fhir.org / packages.simplifier.net) and the projects' GitHub releases. They live in `src/main/resources/fhir-packages/` (about 22 MB) with SHA-256 sums in [package-checksums.txt](package-checksums.txt). The alternative, downloading on first start, would make tests and `docker compose up` depend on a registry being reachable.

| Role | Package | Version | Why this one |
|---|---|---|---|
| ISiK | `de.gematik.isik` | 6.0.0 | gematik's "Stufe 6" release, marked Latest on [gematik/spec-ISiK-Basismodul](https://github.com/gematik/spec-ISiK-Basismodul/releases) (2026-07-01) and the registry's `latest` dist-tag. It bundles all ISiK modules (178 StructureDefinitions). Stufe 5 still receives technical corrections (5.2.0); this project targets Stufe 6. |
| MII | `de.medizininformatikinitiative.kerndatensatz.base` | 2026.0.1 | Person, Fall, Diagnose, Prozedur. Latest non-ballot release (2026-07-22); `2027.0.0-ballot` is deliberately not used. |
| MII | `de.medizininformatikinitiative.kerndatensatz.laborbefund` | 2026.0.3 | Laboratory module, `latest` on the registry. |

The dependencies are the transitive closure of those three `package.json` files, taken from the registry (full list in `FhirPackages.java`). Where packages ask for different versions of the same dependency (for example `de.basisprofil.r4` 1.5.4 and 1.6.0), the version the ISiK package pins wins. `hl7.fhir.r4.core` is not vendored because HAPI ships it. `hl7.fhir.r4.examples` and the SMART/IPA packages are skipped; nothing validated here references them.

**All packages are loaded with `NpmPackageValidationSupport.loadPackageFromClasspath`.** HAPI does not resolve package dependencies, so dependencies load first and the three profile packages last. `SnapshotGeneratingValidationSupport` builds snapshots for the differential-only profiles. `hl7.fhir.uv.xver-r5.r4` is needed because ISiK Encounter and Schedule profiles use cross-version extensions; without it their snapshots fail to generate.

**The raw JSON goes to the validator, not a parsed HAPI model.** Parsing first would reject a wrong code (`gender: "weiblich"`) before validation. Sending the string lets the validator report it as an issue with a path. Jackson reads only `resourceType`, `id` and `meta.profile` for the report header and rejects input that is not a JSON object with a `resourceType` (HTTP 400).

**A failing validation is HTTP 200 with `valid: false`.** 400 is reserved for requests that cannot be validated at all: unparseable JSON, no `resourceType`, an unknown `profile` parameter.

**Per-issue profile comes from the validator's message.** HAPI's message object has no profile field, but the instance validator ends its profile-related messages with `(from <canonical>|<version>)`. `profileOf` extracts that; the field is null for base-spec findings.

**No CLI.** `curl -d @file.json` against the endpoint covers scripting, and a second entry point would double what has to be tested.

## Limits

- **Terminology is not validated for external code systems.** LOINC, SNOMED CT, ICD-10-GM and OPS are licensed or very large and are not bundled, so codes in them are not checked against their value sets; the validator reports `CodeSystem is unknown and can't be validated` as a warning. Bindings to code systems inside the packages and in HL7 core (for example `AdministrativeGender`) are checked and fail as errors.
- **Startup takes several seconds and the first validation a few more**, because snapshots are generated lazily. Later requests are fast.
- **`dom-6` (no narrative) shows up as a warning** on every sample, because the samples carry no `text`. It is a base-spec best-practice rule, not an ISiK or MII requirement.
- HAPI's validator is not a replacement for the official test suites (gematik Referenzvalidator, MII conformance checks). It is a fast first check.

## Layout

```
src/main/java/de/ibourk/validator/
  ValidatorApplication      Spring Boot entry point
  ValidationController      POST /api/validate, GET /api/packages
  ProfileValidator          builds the HAPI validator, produces the Report
  Report                    response model (summary + issues)
  FhirPackages              the pinned package list
src/main/resources/
  fhir-packages/            vendored .tgz packages
  static/                   the report UI and the six sample resources
```
