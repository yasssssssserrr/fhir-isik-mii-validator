# Lessons from validating against ISiK, MII and the Swiss profiles

Notes from building this validator and the [ch-ips-viewer](https://github.com/yasssssssserrr/ch-ips-viewer) against the German ISiK and MII Kerndatensatz profiles and the Swiss CH IPS and CH EMR profiles. Everything here comes from the two repositories, their commit history, the packages they bundle, or the publishers' own release pages (gematik on GitHub, fhir.ch). Where a statement could not be checked, it says so. Versions are those pinned in the [README](../README.md).

## 1. Packages: pinning is not enough, the dependencies disagree

The five profile packages bring 17 dependency packages (`FhirPackages.java`). HAPI does not resolve package dependencies, so the load order is written by hand: dependencies first, profile packages last.

The `package.json` files of the pinned packages ask for different versions of the same thing:

| Dependency | Asked for by |
|---|---|
| `ch.fhir.ig.ch-core` 6.0.0 | CH IPS 2.0.0, CH EMED 6.0.0 |
| `ch.fhir.ig.ch-core` 7.0.0-ballot | CH EMR 1.0.0-ballot |
| `de.basisprofil.r4` 1.6.0 | ISiK 6.0.0 |
| `de.basisprofil.r4` 1.5.4 | MII Base 2026.0.1 |
| MII Base 2026.0.0 | ISiK 6.0.0 (the validator loads 2026.0.1) |

`hl7.terminology.r4` and `hl7.fhir.uv.extensions.r4` differ in the same way. CH Core is the sharp case: both versions use the same canonical URLs, so only one can be loaded. The newest is loaded, and the CH IPS and CH EMR examples validate against it without errors. That does not show the profiles behave identically under CH Core 6.0.0; I did not test that, nor the other pairs.

"Latest" needs a date as well as a version: gematik published ISiK 5.2.0 on 2026-10-19, after 6.0.0 on 2026-07-01 (GitHub releases of `gematik/spec-ISiK-Basismodul`). CH EMR is a ballot (STU 1 Ballot 1, build of 2026-06-12, <https://fhir.ch/ig/ch-emr/>), so anything built on it can break when the final version comes out. CH IPS 2.0.0 is STU 2, active as of 2025-12-16 (<https://fhir.ch/ig/ch-ips/>).

The packages are vendored with SHA-256 sums in [package-checksums.txt](package-checksums.txt), so tests and `docker compose up` need no registry. The date of MII Base 2026.0.1 (2026-07-22) comes from its `package.json`; I found no release page for it, because the base package is built from several module repositories.

## 2. What broke, and what found it

`ConformanceTest` validates every example that the five packages publish against the profile it declares, and requires zero errors: 437 examples, 392 validated, 45 skipped with a stated reason each (section 4). It found two defects that the hand-written samples had not (commit `46a7aa3`):

- **The cross-version package overrode R4 value sets.** `hl7.fhir.uv.xver-r5.r4` is needed because ISiK Encounter and Schedule use cross-version extensions. But it also ships R5 ValueSets and CodeSystems under R4 canonical URLs, which made a valid `MedicationStatement.status = active` and Questionnaire item type `choice` fail. Only its StructureDefinitions are loaded now.
- **A missing code system looks like an invalid code.** See section 3.

The validator also needs about 1.5 GB of heap and fails at 1 GB; CI needed 3 GB, then 4 GB with several validators alive in the tests (`69466ad`, `d672839`).

## 3. Terminology: what an offline validator can say

LOINC, SNOMED CT, ICD-10-GM and OPS are not bundled; the BfArM packages are distributed from BfArM's own site under its download terms. Without them HAPI reports an error even for a correct code. `ProfileValidator` turns those into warnings starting "Terminology not checked:". The match is a regular expression over HAPI's message text and a list of system URLs, which is brittle: a HAPI upgrade that rewords a message would turn a warning back into an error, and only the conformance test would notice.

Slicing is affected too. Three ISiK pupil-reaction Observations pick their slice through a binding to a LOINC value set. Offline the slices cannot be told apart, so the missing terminology shows up as a profile error.

Without terminology, only syntax is checked: ICD-10-GM and OPS by format, numeric LOINC codes by check digit. All 1,028 distinct LOINC codes in the bundled packages pass. A well-formed code that does not exist also passes.

The opt-in terminology server (`--tx-server`) was tried once by hand against [fhir-terminology-service](https://github.com/yasssssssserrr/fhir-terminology-service), CLI only: a code in its small sample passed, a wrong display gave a warning, codes outside the sample gave errors. It was not tried against a full LOINC or SNOMED CT release.

## 4. Where the packages and the validator disagree

All three cases are in the skip list or allowances of `ConformanceTest`.

- **`Quantity.system` with an edition.** 29 Swiss EMR examples write `http://snomed.info/sct|<edition>`. The closed dosage slices (`conformsTo ch-emed-dosage`) do not match that form; with the plain system URL the same example matches (checked by hand on `MedicationStatement-UC1-MedicationStatement-BelocZok.json`). The validator reads the slice correctly and the published examples fail the published profile. I have not reported this, and I do not know whether profile or examples should change.
- **Standalone examples with references.** Swiss profiles want references to resolve inside a Bundle, but many examples are single resources pointing at other files. The "Bundled or contained reference not found" error is ignored for standalone resources only.
- **13 examples declare no profile.**

With the 3 pupil examples, the skips add up to 45 (13 + 3 + 29).

## 5. Absence has to be said, not left out

CH EMR makes the Composition sections for medication, allergies, problems and emergency contacts mandatory (1..1 in `StructureDefinition-ch-emr-composition`, read from the bundled package), and the sections I listed all have an optional `emptyReason` (0..1). A record with no known allergies still contains the section and says why it is empty. The CH EMR examples use `nilknown`, `notasked` and `unavailable` (10 example files carry an `emptyReason`).

The viewer keeps these apart (`docs/ARCHITECTURE.md` there): explicit "none known" is shown as a statement; empty with a reason (unavailable, not asked, withheld) looks different and is never shown as "none"; an empty section with no reason, and a section missing from the Bundle ("not documented"), are two more cases. Missing data is never shown as a negative finding.

Judgment calls the guides do not make for you:

- `data-absent-reason` counts as "none" only for `not-applicable` and `asked-declined-none`; any other value is unknown. This is my choice, documented and tested.
- The IPS value sets are rooted at SNOMED CT `716186003` and `160245001`, treated as "none known". Child concepts (`409137002`, `429625007`, `428607008`) are also recognised; I did not verify those against the packages.
- The IPS 1.x code system `absent-unknown-uv-ips` is accepted for tolerance only. It is not in the bundled `hl7.fhir.uv.ips` 2.0.0 package (checked by listing it).

The validator cannot say whether such a statement is true, only that the structure allows it.

## 6. Multilingual display

The viewer uses what the data offers: the FHIR `translation` extension on `_text` and `_display`, and a `designation` list (not an R4 `Coding` element, but present in terminology exports). It picks the wording for the selected language, otherwise shows the original text unchanged, and always shows the codes. Nothing is machine-translated. The interface strings (de, fr, it, en) are machine-drafted and need native review, as the viewer README states. I did not load `ch-term` in the viewer, so I do not know how complete its French and Italian designations are.

## 7. What the validator proves, and what it does not

"Valid" means: no error from HAPI, with the bundled packages, without most terminology. It does not mean conformance to gematik's or the MII's own test procedures (I did not run both on the same input), that codes exist, or that data is clinically right.

It did find real problems in my own work. Running the viewer against the validator with the Swiss profile set showed generated examples with empty arrays (`coding: []`, `author: []`), date-only values for `DocumentReference.date`, and sections without entries and without narrative (viewer commit `c075e7e`). The rule that asks for the narrative is probably `cmp-1` in the CH EMR Composition ("text.exists() or entry.exists() or section.exists()"); I read it in the bundled profile but did not re-run the validator to confirm it was the message that appeared. The viewer's examples are still not profile-validated as a set.

## 8. What I would do differently

- Generate the dependency table from the `package.json` files in a script, and fail CI on conflicts not on an accepted list.
- Run the official gematik validator on the ISiK samples in CI, to measure where it and HAPI differ.
- Match "terminology not checked" through structured validator output, not message text.
- Validate the viewer's examples against the profiles from its first commit.
- Report the `Quantity.system` edition issue upstream once I know which side should change.
- Test CH IPS under both CH Core versions, and ISiK with MII Base 2026.0.0.

## Not verified

Behaviour under other dependency versions; agreement between HAPI and the official validators; the three SNOMED child concepts; a release page for MII Base 2026.0.1. Simplifier.net and packages.fhir.org were not consulted beyond the earlier registry check in the architecture notes.
