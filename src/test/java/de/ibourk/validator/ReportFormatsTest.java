package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** SARIF and Markdown rendering, on hand-built reports so no validator has to load. */
class ReportFormatsTest {

    private static final String PROFILE = "https://gematik.de/fhir/isik/StructureDefinition/ISiKPatient|6.0.0";

    private static Cli.Outcome outcome(String file, Report.Issue... issues) {
        return new Cli.Outcome(Path.of(file), Report.of("Patient", "p", List.of(PROFILE), List.of(issues), List.of()),
                null);
    }

    private static Report.Issue issue(String severity, String path, Integer line, String message, String profile) {
        return new Report.Issue(severity, path, line, message, profile, null);
    }

    private static JsonNode sarif(Cli.Outcome... outcomes) {
        return JsonMapper.builder().build().readTree(SarifJson.of(List.of(outcomes)));
    }

    @Test
    void sarifHasTheRequiredStructureAndMapsAnErrorToItsFileAndLine() {
        JsonNode doc = sarif(outcome("samples/bad.json",
                issue("error", "Patient.identifier", 7, "minimum required = 1", PROFILE)));

        assertThat(doc.path("version").asString()).isEqualTo("2.1.0");
        assertThat(doc.path("$schema").asString()).contains("sarif-2.1.0");
        JsonNode run = doc.path("runs").get(0);
        assertThat(run.path("tool").path("driver").path("name").asString()).isEqualTo("fhir-isik-mii-validator");
        assertThat(run.path("tool").path("driver").path("rules").get(0).path("id").asString())
                .isEqualTo("fhir/ISiKPatient");
        JsonNode result = run.path("results").get(0);
        assertThat(result.path("ruleId").asString()).isEqualTo("fhir/ISiKPatient");
        assertThat(result.path("level").asString()).isEqualTo("error");
        assertThat(result.path("message").path("text").asString()).isEqualTo("minimum required = 1");
        assertThat(result.path("properties").path("fhirPath").asString()).isEqualTo("Patient.identifier");
        assertThat(result.path("properties").path("profile").asString()).isEqualTo(PROFILE);
        JsonNode location = result.path("locations").get(0).path("physicalLocation");
        assertThat(location.path("artifactLocation").path("uri").asString()).isEqualTo("samples/bad.json");
        assertThat(location.path("region").path("startLine").asInt()).isEqualTo(7);
    }

    @Test
    void sarifKeepsWarningsButDropsInformationAndUncheckedTerminology() {
        JsonNode doc = sarif(outcome("a.json",
                issue("warning", "Patient", 1, "real warning", null),
                issue("warning", "Patient", 1, ProfileValidator.TERMINOLOGY_NOT_CHECKED_PREFIX + "loinc", null),
                issue("information", "Patient", 1, "fyi", null)));

        JsonNode results = doc.path("runs").get(0).path("results");
        assertThat(results).hasSize(1);
        assertThat(results.get(0).path("level").asString()).isEqualTo("warning");
        assertThat(results.get(0).path("ruleId").asString()).isEqualTo("fhir/validation");
    }

    @Test
    void sarifLeavesOutTheRegionWhenThereIsNoLine() {
        JsonNode doc = sarif(outcome("a.json", issue("error", "Patient", null, "no line", null)));

        assertThat(doc.path("runs").get(0).path("results").get(0).path("locations").get(0).path("physicalLocation")
                .has("region")).isFalse();
    }

    @Test
    void sarifReportsAnUnreadableFileAsAnError() {
        var unreadable = new Cli.Outcome(Path.of("broken.json"), null, "Not valid JSON: x");

        JsonNode result = sarif(unreadable).path("runs").get(0).path("results").get(0);

        assertThat(result.path("ruleId").asString()).isEqualTo("fhir/unreadable");
        assertThat(result.path("level").asString()).isEqualTo("error");
    }

    @Test
    void sarifUriUsesForwardSlashesAndEncodesSpaces() {
        assertThat(SarifJson.uriOf(Path.of("dir", "my file.json"))).isEqualTo("dir/my%20file.json");
    }

    @Test
    void markdownCountsFilesAndListsEachFailingFileInACollapsibleBlock() {
        String md = MarkdownSummary.of(List.of(
                outcome("ok.json", issue("warning", "Patient", 1, "w", null)),
                outcome("bad.json", issue("error", "Patient.identifier", 3, "minimum required = 1", null))));

        assertThat(md).contains("| 2 | 1 | 1 | 1 | 1 |")
                .contains("<details><summary>bad.json - 1 error(s)</summary>")
                .contains("- `Patient.identifier`: minimum required = 1")
                .doesNotContain("ok.json");
    }

    @Test
    void markdownSaysSoWhenEverythingIsValid() {
        assertThat(MarkdownSummary.of(List.of(outcome("ok.json")))).contains("| 1 | 1 | 0 | 0 | 0 |")
                .contains("All files are valid.");
    }

    @Test
    void markdownEscapesHtmlFromTheValidatedResource() {
        String md = MarkdownSummary.of(List.of(outcome("bad.json",
                issue("error", "Patient.name", 2, "bad <script>alert(1)</script> value", null))));

        assertThat(md).contains("&lt;script&gt;").doesNotContain("<script>");
    }
}
