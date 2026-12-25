# ISiK / MII FHIR Validator

[![CI](https://github.com/yasssssssserrr/fhir-isik-mii-validator/actions/workflows/ci.yml/badge.svg)](https://github.com/yasssssssserrr/fhir-isik-mii-validator/actions/workflows/ci.yml)

Validates FHIR R4 resources against the German **ISiK** (gematik, Stufe 6) and **MII Kerndatensatz** (Base and Laborbefund) profiles and the Swiss **CH IPS** and **CH EMR** profiles with the HAPI FHIR validator, and returns a readable report grouped by severity. It runs offline: the profile packages are pinned and bundled.

| Profile set | Package | Version |
|---|---|---|
| ISiK | `de.gematik.isik` | 6.0.0 |
| MII Base (Person, Fall, Diagnose, Prozedur) | `de.medizininformatikinitiative.kerndatensatz.base` | 2026.0.1 |
| MII Labor | `de.medizininformatikinitiative.kerndatensatz.laborbefund` | 2026.0.3 |
| CH IPS (Swiss International Patient Summary) | `ch.fhir.ig.ch-ips` | 2.0.0 |
| CH EMR (Swiss electronic patient record summary) | `ch.fhir.ig.ch-emr` | 1.0.0-ballot |

CH EMR is an STU1 ballot that runs until the end of 2026, so its profiles may still change. The Swiss packages depend on CH Core 7.0.0-ballot, CH Term 3.4.0 and CH EMED 6.0.0, which are bundled too.

A German ISiK Patient without an identifier, as the report UI shows it:

![Report for an ISiK Patient that is not valid: three errors, each with its path and the profile that raised it](docs/img/report-invalid-patient.png)

A Swiss CH IPS document Bundle: every entry gets its own verdict, so the failing one is easy to find.

![Report for a CH IPS Bundle with eleven entries; entry 10, a Procedure, is not valid because Procedure.status is missing](docs/img/report-bundle-entries.png)

Design, package choices and limits: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md). What building this against ISiK, MII and the Swiss profiles taught: [docs/LESSONS.md](docs/LESSONS.md).

**[Live demo](https://yptqctlpf66hmcpweakkzmdz2e0zrxqy.lambda-url.eu-north-1.on.aws/)** on AWS Lambda. It is public, so use synthetic data only. The first request after a quiet period takes about 40 seconds, and the first large Bundle about 20 more.

## Run

Needs Java 17, or Docker.

```powershell
./mvnw spring-boot:run
```

```powershell
docker compose up --build
```

Open <http://localhost:8080> for the report UI: paste a resource, drop a `.json` file on the box or open one, optionally pick a profile from the list of bundled ones, and validate. Clicking an issue's path selects its line in the resource, and the report can be downloaded as JSON. `/?sample=bundle-mixed.json&run=1` opens a sample and validates it right away. Startup takes several seconds while the packages load. All packages are held in memory, so the app needs about 1.5 GB of Java heap (about 2 GB of RAM); the Docker image sizes its heap from the container's memory.

To check codes in LOINC, SNOMED CT and the like against a real terminology server, set `VALIDATOR_TX_SERVER` to its base URL (CLI: `--tx-server <url>`). It is off by default, because the codes in your resources are sent to that server; use one you are allowed to send data to. What the bundled packages define is still answered locally, only the rest goes to the server, and "terminology not checked" warnings are no longer produced. If the server cannot be reached or refuses, nothing is validated: the API answers HTTP 502 and the CLI reports the file as failed. It is tested against a stub server in the test suite, and once by hand: the CLI was run with `--tx-server` against [fhir-terminology-service](https://github.com/yasssssssserrr/fhir-terminology-service): a code of its sample passed, a wrong display came back as a warning with the server's message, and codes outside its sample (the service holds only a small sample unless it is given a release) came back as errors. Only the CLI was tried that way, not the API or the UI, and not against a full LOINC or SNOMED CT release; the public tx.fhir.org answers 401 at the moment.

To let a browser app on another origin call the API, set `VALIDATOR_CORS_ALLOWED_ORIGINS` (comma separated, for example `http://localhost:5173`). It is off by default and applies to `/api/**` for GET and POST.

## AWS Lambda

The live demo runs [Dockerfile.lambda](Dockerfile.lambda) (the same jar behind the AWS Lambda Web Adapter) with 3008 MB, a 120 second timeout and a function URL. Build it from a clean checkout, push it to ECR and point the function at it:

```powershell
docker build --platform linux/amd64 --provenance=false -f Dockerfile.lambda -t <ecr-repository-url>:latest .
docker push <ecr-repository-url>:latest
aws lambda update-function-code --function-name isik-validator --image-uri <ecr-repository-url>:latest
```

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

For a Bundle, each entry is validated against the profiles it declares; `entries` lists every entry with its own verdict and each issue carries its `entry` index. The Bundle is valid only if every entry is.

`valid` is false when there is at least one error. A failing validation is still HTTP 200; HTTP 400 means the request could not be validated (not JSON, no `resourceType`, unknown `profile`). `GET /api/packages` lists the pinned packages, and `GET /api/profiles` the resource profiles they define (`url`, `name`, `type`, `pkg`); any `url` works as a `profile` parameter.

## Command line

For CI pipelines. Validates files and folders (searched recursively) and sets the exit code: 0 all valid, 1 at least one invalid, 2 unusable arguments.

```powershell
java -jar target/fhir-isik-mii-validator-1.0.0.jar validate path/to/resources --junit report.xml
```

```text
FAIL samples/isik-patient-invalid.json (3 errors, 1 warnings)
  Patient: Patient.identifier: minimum required = 1, but only found 0 (from https://gematik.de/fhir/isik/StructureDefinition/ISiKPatient|6.0.0)
PASS samples/isik-patient-valid.json (0 errors, 1 warnings)
2 file(s), 1 valid, 1 invalid
```

`--profile <canonical URL>` (repeatable) overrides `meta.profile`. Reports, each optional:

| Flag | Output |
|---|---|
| `--junit <file>` | JUnit XML, one test case per file |
| `--sarif <file>` | SARIF 2.1.0 for GitHub Code Scanning: errors and warnings with file, line and profile; information and "terminology not checked" warnings are left out |
| `--tx-server <url>` | Check external code systems against this terminology server (see Run); also read from `VALIDATOR_TX_SERVER` |
| `--markdown <file>` | A summary table plus a collapsible list of errors per failing file, for `$GITHUB_STEP_SUMMARY` or a PR comment |

### In GitHub Actions

Annotate pull requests and show a summary (validates the FHIR files under `fhir/`; build the jar with `./mvnw -DskipTests package`):

```yaml
- run: java -jar target/fhir-isik-mii-validator-1.0.0.jar validate fhir --sarif fhir.sarif --markdown summary.md
- run: cat summary.md >> "$GITHUB_STEP_SUMMARY"
  if: ${{ !cancelled() }}
- uses: github/codeql-action/upload-sarif@v4
  if: ${{ !cancelled() }}
  with:
    sarif_file: fhir.sarif
```

The first step fails when a file is invalid; `if: !cancelled()` makes the summary and the SARIF upload run anyway. `--markdown` overwrites its file, hence the `cat >>` to keep other steps' summaries. Code Scanning annotates only files that are part of the repository and the pull request.

## Samples

[`src/main/resources/static/samples/`](src/main/resources/static/samples) holds synthetic resources in valid/invalid pairs: ISiK Patient, MII Patient and MII laboratory Observation. The tests validate each of them and assert the expected result.

There is also a CH IPS document Bundle pair (valid, and one with a missing `Procedure.status` in the last entry).

Beyond those, `ConformanceTest` validates all 437 example resources that the ISiK, MII and Swiss packages publish and requires zero errors (392 are validated; 45 are skipped with a stated reason: 13 declare no profile, 3 need LOINC to pick a slice, 29 write `Quantity.system` as `http://snomed.info/sct|<edition>`, which the closed dosage slices of CH EMR do not match). Swiss examples that are standalone resources are not penalised for references into other example files, because the profiles ask for those to be in the same Bundle.

## Limits

LOINC, SNOMED CT, ICD-10-GM and OPS are not bundled (BfArM's packages are only available under its own download terms), so findings caused by their absence are reported as warnings ("Terminology not checked: ...") rather than errors, and the codes are not verified. How a code is written is still checked, without the terminology: ICD-10-GM and OPS codes by their format (`E11.9`, not `E119`; `5-470.11`, not `5470.11`), and numeric LOINC codes by their check digit (`2339-0` is right, `2339-1` is not). A typo is an error, but a well-formed code that does not exist passes. This is a fast first check, not a replacement for the official conformance test suites.

## Tests

```powershell
./mvnw verify
```

CI runs this on Java 17 and then starts the Docker image and checks that a valid and an invalid resource get the right verdict.

## Related projects

The validator can check external codes against a terminology server such as [fhir-terminology-service](https://github.com/yasssssssserrr/fhir-terminology-service) (`--tx-server`; tried once by hand, see Run), and [ch-ips-viewer](https://github.com/yasssssssserrr/ch-ips-viewer) can send a Bundle to a running validator. See [how the projects relate](https://github.com/yasssssssserrr/yasssssssserrr#how-the-projects-relate).

## Licenses

Code: MIT, see [LICENSE](LICENSE). The bundled FHIR packages keep the licenses their publishers declare in each package (ISiK: gematik; MII modules: CC-BY-4.0; HL7 and other packages: see their `package.json`). Checksums are in [docs/package-checksums.txt](docs/package-checksums.txt).
