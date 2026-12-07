# Lessons from validating against ISiK, MII and the Swiss profiles

Notes from building this validator and the [ch-ips-viewer](https://github.com/yasssssssserrr/ch-ips-viewer) against the German ISiK and MII Kerndatensatz profiles and the Swiss CH IPS and CH EMR profiles. Everything here comes from the two repositories, their commit history, or the packages they bundle. Where a statement could not be checked, it says so. Versions are those pinned in the [README](../README.md).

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

`hl7.terminology.r4` (7.0.1, 7.1.0, 7.2.0) and `hl7.fhir.uv.extensions.r4` (5.2.0, 5.3.0) differ in the same way. CH Core is the sharp case: both versions use the same canonical URLs, so only one can be loaded. The newest is loaded, and the CH IPS and CH EMR examples validate against it without errors. That shows the combination works for those examples. It does not show that the profiles behave identically under CH Core 6.0.0, and I did not test that. The same holds for the other pairs: the conformance test passes, and I did not compare each against the version the other package asked for.

"Latest" needs a date as well as a version. gematik published ISiK 5.2.0 on 2026-10-19, after 6.0.0 on 2026-07-01 (GitHub releases of `gematik/spec-ISiK-Basismodul`): Stufe 5 still gets corrections after Stufe 6 exists. MII also has ballot releases (`2027.0.0-ballot`) newer than the ones used here; ballot versions are not used where a release exists.

CH EMR is a ballot (STU 1 Ballot 1, build of 2026-06-12, <https://fhir.ch/ig/ch-emr/>). Anything built on it can break when the final version comes out. CH IPS 2.0.0 is STU 2, active as of 2025-12-16 (<https://fhir.ch/ig/ch-ips/>).

The packages are vendored with SHA-256 sums in [package-checksums.txt](package-checksums.txt), so tests and `docker compose up` do not depend on a registry. The versions were checked against the registry, and for ISiK, MII Labor (2026.0.3, released 2026-06-11) and the Swiss IGs also against GitHub releases or fhir.ch. The date of MII Base 2026.0.1 (2026-07-22) comes from its `package.json`; I did not find a release page for it, because the base package is built from several module repositories.

## 2. What broke, and what found it

The most useful test is `ConformanceTest`: it validates every example that the five packages publish against the profile it declares, and requires zero errors. 437 examples are found, 392 validated and 45 skipped, each skip with a stated reason (section 4). It found two defects in the validator setup that the hand-written samples had not (commit `46a7aa3`):

- **The cross-version package overrode R4 value sets.** `hl7.fhir.uv.xver-r5.r4` is needed because ISiK Encounter and Schedule use cross-version extensions; without it their snapshots do not generate. But it also ships R5 ValueSets and CodeSystems under the R4 canonical URLs. Loaded as a whole, it made a valid `MedicationStatement.status = active` and Questionnaire item type `choice` fail. Only its StructureDefinitions are loaded now.
- **A missing code system looks like an invalid code.** See section 3.

A practical cost: the validator needs about 1.5 GB of heap and fails at 1 GB. The CI test JVM ran out of heap, was given 3 GB (`69466ad`), and then 4 GB once three validators were alive at once in the tests (`d672839`); the test classes now share one validator.

## 3. Terminology: what an offline validator can say

LOINC, SNOMED CT, ICD-10-GM and OPS are not bundled. SNOMED CT and LOINC are large or licensed, and the BfArM packages are distributed from BfArM's own site under its download terms. Without them HAPI reports an error even for a correct code. `ProfileValidator` turns those errors into warnings that start with "Terminology not checked:". The match is a regular expression over HAPI's message text and a list of system URLs. That is brittle: a HAPI upgrade that rewords a message would turn a warning back into an error, and the only protection is the conformance test.

The same gap affects slicing. Three ISiK pupil-reaction Observations pick their slice through a binding to a LOINC value set. Offline, the validator cannot tell the slices apart, so those examples are skipped. When slices are discriminated by a binding, the missing terminology shows up as a profile error, not as a missing code system.

What is checked without terminology is syntax: ICD-10-GM and OPS codes by format, numeric LOINC codes by their check digit. All 1,028 distinct LOINC codes in the bundled packages pass, so the check does not flag real data. A well-formed code that does not exist still passes. The OPS pattern rests mostly on BfArM's published code structure, because the packages hold few OPS codes (10).

There is an opt-in terminology server (`--tx-server`). It was tried once by hand against [fhir-terminology-service](https://github.com/yasssssssserrr/fhir-terminology-service), CLI only: a code in that service's small sample passed, a wrong display came back as a warning, and codes outside the sample came back as errors. It was not tried against a full LOINC or SNOMED CT release, and the public tx.fhir.org answered 401 at the time.

## 4. Where the packages and the validator disagree

All three cases are in the skip list or the allowances of `ConformanceTest`.

- **`Quantity.system` with an edition.** 29 Swiss EMR examples write `http://snomed.info/sct|<edition>`. The closed dosage slices (`conformsTo ch-emed-dosage`) do not match that form; with the plain system URL the same example matches (checked by hand on `MedicationStatement-UC1-MedicationStatement-BelocZok.json`). The validator reads the slice correctly, and the published examples fail the published profile. I have not reported this to the authors, and I do not know whether the profile or the examples are meant to change.
- **Standalone examples with references.** Swiss profiles want references to resolve inside a Bundle, but many examples are single resources pointing at other files. They get "Bundled or contained reference not found", which the test ignores for standalone resources only.
- **13 examples declare no profile**, so there is nothing to conform to.

With the 3 pupil-reaction examples from section 3 the skips add up to 45 (13 + 3 + 29).

## 5. Absence has to be said, not left out

CH EMR makes the Composition sections for medication, allergies, problems and emergency contacts mandatory (1..1 in `StructureDefinition-ch-emr-composition`, read from the bundled package), and the sections I listed all have an optional `emptyReason` (0..1). A record with no known allergies therefore still contains the section, and says why it is empty. The CH EMR examples use `nilknown`, `notasked` and `unavailable` as `emptyReason` (10 of the example files carry one).

The viewer treats these as different statements (`docs/ARCHITECTURE.md` in that repository): an explicit "none known" is shown as a statement; an empty section with a reason (unavailable, not asked, withheld) is shown differently and never as "none"; an empty section with no reason, and a section missing from the Bundle ("not documented"), are two more cases. Missing data is never shown as a negative finding.

Judgment calls that the guides do not make for you:

- `data-absent-reason` is read as "none" only for `not-applicable` and `asked-declined-none`; every other value counts as unknown. This is my choice, documented and tested, not a rule from a guide.
- Coded "no known allergy" or "no known problem" entries: the IPS value sets are rooted at SNOMED CT `716186003` and `160245001`, and those concepts are treated as "none known". The child concepts (`409137002`, `429625007`, `428607008`) are also recognised, and I did not verify those against the packages.
- The legacy IPS 1.x code system `absent-unknown-uv-ips` is accepted for tolerance only. It is not in the `hl7.fhir.uv.ips` 2.0.0 package bundled here (checked by listing the package); the viewer's notes say the same for 2.0.1.

The validator cannot say whether such a statement is true. It can only show that the structure allows it.

## 6. Multilingual display

CH EMR is published in German and French on fhir.ch, CH IPS also in English. Real data carries one language per concept plus, sometimes, translations. The viewer uses what the data offers: the FHIR `translation` extension on `_text` and `_display`, and a `designation` list, which is not an R4 `Coding` element but appears in terminology exports. It picks the wording for the selected language and otherwise shows the original text unchanged. Codes are always shown next to the label so a reader can check it. Nothing is machine-translated.

The interface strings (German, French, Italian, English) are different: they were drafted by machine and need review by native speakers, as the viewer's README states. I did not load `ch-term` in the viewer, so I do not know how complete its French and Italian designations are.

## 7. What the validator proves, and what it does not

"Valid" here means: no error from the HAPI validator, with the bundled packages, without most terminology. It does not mean:

- conformant to gematik's or the MII's own test procedures. HAPI is a fast first check, not the official validators, and I did not run both on the same input to compare;
- that codes exist (section 3);
- that the data is clinically right. Samples are synthetic.

It did find real problems in my own work. Running the viewer against the validator with the Swiss profile set showed that the generated examples contained empty arrays (`coding: []`, `author: []`), date-only values for `DocumentReference.date`, and sections without entries and without narrative. The generator was fixed (viewer commit `c075e7e`). I did not record which rule asked for the narrative. The viewer's examples are still not profile-validated as a set; its README says the validator still reports, for example, a missing `Composition.author`.

## 8. What I would do differently

- Generate the dependency table above from the `package.json` files in a script, and fail CI when a version conflict appears that is not on a list of accepted ones.
- Run the official gematik validator on the ISiK samples in CI as well, to measure where HAPI and it differ, instead of assuming they match.
- Match "terminology not checked" through structured data from the validator (issue type, message id) rather than message text.
- Validate the viewer's examples against the profiles from the first commit, not after the viewer was finished.
- Report the `Quantity.system` edition issue upstream, with the example and the slice, once I know whether the profile or the examples are meant to change.
- Test CH IPS under both CH Core versions, and ISiK with MII Base 2026.0.0 as it asks for.

## Not verified

- Behaviour of the profiles under dependency versions other than the ones loaded.
- Whether HAPI and the official gematik or MII validators agree on these examples.
- The three SNOMED child concepts for "no known allergy" against the packages.
- The release page of MII Base 2026.0.1. Simplifier.net and packages.fhir.org were not consulted for this write-up beyond what the registry check in the architecture notes covered.
