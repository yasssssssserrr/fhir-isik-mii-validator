# ISiK / MII FHIR Validator

[![CI](https://github.com/yasssssssserrr/fhir-isik-mii-validator/actions/workflows/ci.yml/badge.svg)](https://github.com/yasssssssserrr/fhir-isik-mii-validator/actions/workflows/ci.yml)

Validates FHIR R4 resources against the German **ISiK** (gematik, Stufe 6) and **MII Kerndatensatz** (Base and Laborbefund) profiles with the HAPI FHIR validator, and returns a readable report grouped by severity. It runs offline: the profile packages are pinned and bundled.

| Profile set | Package | Version |
|---|---|---|
| ISiK | `de.gematik.isik` | 6.0.0 |
| MII Base (Person, Fall, Diagnose, Prozedur) | `de.medizininformatikinitiative.kerndatensatz.base` | 2026.0.1 |
| MII Labor | `de.medizininformatikinitiative.kerndatensatz.laborbefund` | 2026.0.3 |

Design, package choices and limits: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Run

Needs Java 17, or Docker.

```powershell
./mvnw spring-boot:run
```

```powershell
docker compose up --build
```

Open <http://localhost:8080> for the report UI. Startup takes several seconds while the packages load.

## Use the API

`POST /api/validate` takes one FHIR R4 JSON resource and checks it against the profiles in its `meta.profile`. Add `?profile=<canonical URL>` (repeatable) to check against other profiles instead.

```powershell
curl -H "Content-Type: application/json" -d "@src/main/resources/static/samples/isik-patient-invalid.json" http://localhost:8080/api/validate
```

Sample report (shortened):

```json
{
  "resourceType": "Patient",
  "resourceId": "isik-patient-invalid",
  "profiles": ["https://gematik.de/fhir/isik/StructureDefinition/ISiKPatient"],
  "valid": false,
  "counts": { "error": 3, "information": 1, "warning": 1 },
  "issues": [
    {
      "severity": "error",
      "path": "Patient",
      "line": 1,
      "message": "Patient.identifier: minimum required = 1, but only found 0 (from https://gematik.de/fhir/isik/StructureDefinition/ISiKPatient|6.0.0)",
      "profile": "https://gematik.de/fhir/isik/StructureDefinition/ISiKPatient|6.0.0"
    }
  ]
}
```

`valid` is false when there is at least one error. A failing validation is still HTTP 200; HTTP 400 means the request could not be validated (not JSON, no `resourceType`, unknown `profile`). `GET /api/packages` lists the pinned packages.

## Samples

[`src/main/resources/static/samples/`](src/main/resources/static/samples) holds synthetic resources in valid/invalid pairs: ISiK Patient, MII Patient and MII laboratory Observation. The tests validate each of them and assert the expected result.

## Limits

LOINC, SNOMED CT, ICD-10-GM and OPS are not bundled, so codes from them are reported as warnings ("CodeSystem is unknown and can't be validated") rather than checked. This is a fast first check, not a replacement for the official conformance test suites.

## Tests

```powershell
./mvnw verify
```

CI runs this on Java 17 and then starts the Docker image and checks that a valid and an invalid resource get the right verdict.

## Licenses

Code: MIT, see [LICENSE](LICENSE). The bundled FHIR packages keep the licenses their publishers declare in each package (ISiK: gematik; MII modules: CC-BY-4.0; HL7 and other packages: see their `package.json`). Checksums are in [docs/package-checksums.txt](docs/package-checksums.txt).
