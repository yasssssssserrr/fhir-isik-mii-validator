# Architecture

A small Spring Boot service that validates FHIR R4 resources against the German ISiK (gematik) and Medizininformatik-Initiative (MII Kerndatensatz) profiles with the HAPI FHIR instance validator, and returns a grouped, readable report.

## Scope

In scope:

- One JSON resource per request, validated against the profiles it declares in `meta.profile`, or against canonical URLs given in the request.
- A JSON report (`valid`, counts per severity, issues with path, message, severity and the profile that raised them) and a single-page UI that renders it.
- Pinned, vendored profile packages, so the service starts and validates offline.

- Bundles: every entry is validated against the profiles it declares, and the report says which entry failed.
- A command line mode for CI: validates files and folders, sets the exit code, writes JUnit XML, SARIF and a Markdown summary.
- A conformance test that validates every example the profile packages publish.

Out of scope: XML input, a FHIR server, persistence, authentication, and terminology validation against LOINC, SNOMED CT, ICD-10-GM and OPS (see [Limits](#limits)).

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
| CH IPS | `ch.fhir.ig.ch-ips` | 2.0.0 | Swiss International Patient Summary, `latest` on the registry. |
| CH EMR | `ch.fhir.ig.ch-emr` | 1.0.0-ballot | The only published version: an STU1 ballot that runs to the end of 2026, so its profiles may still change. |

The Swiss packages bring `ch.fhir.ig.ch-core` 7.0.0-ballot, `ch.fhir.ig.ch-term` 3.4.0, `ch.fhir.ig.ch-emed` 6.0.0 and `ihe.formatcode.fhir` 1.4.0. CH IPS and CH EMED declare CH Core 6.0.0 while CH EMR declares 7.0.0-ballot; both use the same canonical URLs, so only one can be loaded. The newest (7.0.0-ballot) is used, and the CH IPS and CH EMR examples validate cleanly against it (see the conformance test).

The dependencies are the transitive closure of the `package.json` files of the profile packages, taken from the registry (full list in `FhirPackages.java`). Where packages ask for different versions of the same dependency (for example `de.basisprofil.r4` 1.5.4 and 1.6.0), the version the ISiK package pins wins. `hl7.fhir.r4.core` is not vendored because HAPI ships it. `hl7.fhir.r4.examples` and the SMART/IPA packages are skipped; nothing validated here references them.

**All packages are loaded with `NpmPackageValidationSupport.loadPackageFromClasspath`.** HAPI does not resolve package dependencies, so dependencies load first and the profile packages last. `SnapshotGeneratingValidationSupport` builds snapshots for the differential-only profiles. `hl7.fhir.uv.xver-r5.r4` is needed because ISiK Encounter and Schedule profiles use cross-version extensions; without it their snapshots fail to generate. Only its StructureDefinitions are loaded: the package also ships R5 ValueSets and CodeSystems under the R4 canonical URLs, and loading them made valid `MedicationStatement.status = active` and Questionnaire item type `choice` fail. The conformance test below found that.

**The raw JSON goes to the validator, not a parsed HAPI model.** Parsing first would reject a wrong code (`gender: "weiblich"`) before validation. Sending the string lets the validator report it as an issue with a path. Jackson reads only `resourceType`, `id` and `meta.profile` for the report header and rejects input that is not a JSON object with a `resourceType` (HTTP 400).

**A failing validation is HTTP 200 with `valid: false`.** 400 is reserved for requests that cannot be validated at all: unparseable JSON, no `resourceType`, an unknown `profile` parameter.

**Per-issue profile comes from the validator's message.** HAPI's message object has no profile field, but the instance validator ends its profile-related messages with `(from <canonical>|<version>)`. `profileOf` extracts that; the field is null for base-spec findings.

**Unavailable terminology downgrades an error to a warning.** When a code system is not bundled (LOINC, SNOMED CT, EDQM, ISO 11073, IHE format codes, ICD-10-GM, OPS), HAPI reports an error even for a correct code. That says nothing about the resource, so `ProfileValidator` reports it as a warning prefixed `Terminology not checked:`. The match is a fixed list of messages and system URLs, covered by the conformance test. Real binding errors against bundled systems stay errors.

**The conformance test is the main check.** `ConformanceTest` validates all 437 example resources inside the five profile packages against the profiles they declare and requires zero errors. 45 are skipped, each with a stated reason: 13 declare no profile; 3 ISiK pupil-reaction Observations pick their slice with a LOINC value set, which cannot be evaluated offline; 29 Swiss examples write `Quantity.system` as `http://snomed.info/sct|<edition>`, and the closed dosage slices of CH EMR (`conformsTo ch-emed-dosage`) do not match that form (with the plain system URL the same example matches; checked by hand). Two allowances are in the test itself: Swiss standalone resources may have "Bundled or contained reference not found" errors, because the profiles want references to resolve inside a Bundle and the targets are in other example files.

**CORS is off unless asked for.** `validator.cors.allowed-origins` (environment `VALIDATOR_CORS_ALLOWED_ORIGINS`, comma separated) opens `/api/**` for GET and POST to those origins, so a browser app on another origin can call the validator. With the default, no CORS headers are sent.

**The terminology server is opt-in and goes last.** `validator.tx-server` (environment `VALIDATOR_TX_SERVER`, CLI `--tx-server`) adds HAPI's `RemoteTerminologyServiceValidationSupport` at the end of the support chain, so the bundled packages still answer for what they define and only unknown code systems and value sets are sent out. With a server set, the "Terminology not checked" downgrade is off, since the server's answers are real findings; a server failure raises `TerminologyServerException` (HTTP 502) instead of a verdict. It needs `hapi-fhir-client`, the only reason that dependency is in the pom. The syntax checks of `CodeSyntax` run either way.

**Memory is a real requirement.** The packages are held in memory: about 1.5 GB of Java heap is needed (1 GB fails). The Docker image therefore starts the JVM with `-XX:MaxRAMPercentage=75`. In tests, `ConformanceTest` and `ProfileValidatorTest` share one validator (`SharedValidator`), because each one is large.

**Bundles need no extra validation step, only a readable report.** HAPI already validates each entry of a Bundle against the entry's own `meta.profile`. The report adds the missing part: each issue carries the `entry` index parsed from its location (`Bundle.entry[i]`), and `entries` lists every entry with its resource type, id, profiles and its own verdict. The Bundle is `valid` only if no entry has an error.

**The CLI shares the validator, not the web stack.** `java -jar app.jar validate <files or folders> [--profile url] [--junit file] [--sarif file] [--markdown file]` is handled in `ValidatorApplication.main` before Spring starts, so it needs no port and starts faster. Exit code 0: all valid; 1: at least one invalid or unreadable file; 2: unusable arguments. JUnit XML has one test case per file, so CI shows validation results like test results. SARIF carries errors and warnings with file URI and line so GitHub Code Scanning can annotate a pull request; information messages and "terminology not checked" warnings stay out of it because they would bury real findings. The Markdown summary escapes HTML, since messages quote the validated resource.

## Limits

- **Terminology is not validated for external code systems.** LOINC, SNOMED CT, ICD-10-GM and OPS are licensed or very large and are not bundled, so codes in them are not checked against their value sets; the validator reports those findings as warnings (see above). Slicing that depends on such a value set cannot be evaluated either. What can be checked without the terminology is: ICD-10-GM and OPS codes by format, and numeric LOINC codes by their mod-10 check digit (`CodeSyntax`). Run over every code in the bundled packages, all 1,028 distinct LOINC codes pass the check and all 10 OPS codes match the format, so it does not flag real data; the OPS pattern rests mostly on BfArM's published code structure, since the packages hold few OPS codes. LOINC part, answer and group codes (`LA...`, `LP...`) are not checked.
- **ICD-10-GM and OPS are not bundled, and why.** The BfArM FHIR packages (`bfarm.terminologien.icd10gm`, canonical `terminologien.bfarm.de`) are not on packages.fhir.org or Simplifier. BfArM distributes them from its own site, where downloading creates a contract of use that the downloader accepts, so they are not vendored here. The ISiK and MII profiles also reference the HL7 Germany system `http://fhir.de/CodeSystem/bfarm/icd-10-gm`, which is a placeholder without codes, so a downloaded BfArM package would additionally need a verified mapping between the two canonicals. Bindings to code systems inside the packages and in HL7 core (for example `AdministrativeGender`) are checked and fail as errors.
- **Startup takes several seconds and the first validation a few more**, because snapshots are generated lazily. Later requests are fast.
- **`dom-6` (no narrative) shows up as a warning** on every sample, because the samples carry no `text`. It is a base-spec best-practice rule, not an ISiK or MII requirement.
- HAPI's validator is not a replacement for the official test suites (gematik Referenzvalidator, MII conformance checks). It is a fast first check.

## Layout

```
src/main/java/de/ibourk/validator/
  ValidatorApplication      Spring Boot entry point
  ValidationController      POST /api/validate, GET /api/packages, GET /api/profiles
  ProfileCatalog            the resource profiles of the bundled packages, for the UI's profile list
  CorsConfig                optional cross-origin access to /api
  CodeSyntax                ICD-10-GM / OPS format and LOINC check-digit checks
  Cli                       the `validate` command line mode
  JunitXml, SarifJson,      its report formats
  MarkdownSummary
  ProfileValidator          builds the HAPI validator, produces the Report
  Report                    response model (summary + issues)
  FhirPackages              the pinned package list
src/main/resources/
  fhir-packages/            vendored .tgz packages
  static/                   the report UI and the six sample resources
```
