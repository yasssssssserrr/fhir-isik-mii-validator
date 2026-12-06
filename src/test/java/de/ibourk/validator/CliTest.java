package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class CliTest {

    @TempDir
    Path dir;

    private final ByteArrayOutputStream out = new ByteArrayOutputStream();
    private final ByteArrayOutputStream err = new ByteArrayOutputStream();

    private int run(String... args) {
        try {
            return Cli.run(args, new PrintStream(out, true, StandardCharsets.UTF_8),
                    new PrintStream(err, true, StandardCharsets.UTF_8), SharedValidator.get());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private Path sample(String name) throws IOException {
        return Files.writeString(dir.resolve(name), ProfileValidatorTest.sample(name));
    }

    @Test
    void exitsWithZeroWhenEveryFileIsValid() throws IOException {
        sample("isik-patient-valid.json");
        sample("mii-patient-valid.json");

        int code = run(dir.toString());

        assertThat(code).isEqualTo(Cli.OK);
        assertThat(out.toString(StandardCharsets.UTF_8))
                .contains("PASS")
                .contains("2 file(s), 2 valid, 0 invalid");
    }

    @Test
    void exitsWithOneAndWritesJunitWhenAFileIsInvalid() throws IOException {
        sample("isik-patient-valid.json");
        sample("isik-patient-invalid.json");
        Path junit = dir.resolve("report.xml");

        int code = run(dir.toString(), "--junit", junit.toString());

        assertThat(code).isEqualTo(Cli.INVALID);
        assertThat(out.toString(StandardCharsets.UTF_8))
                .contains("FAIL")
                .contains("Patient.identifier: minimum required = 1")
                .contains("2 file(s), 1 valid, 1 invalid");
        assertThat(Files.readString(junit))
                .contains("<testsuite name=\"fhir-validation\" tests=\"2\" failures=\"1\">")
                .contains("<failure message=\"3 error(s)\">");
    }

    @Test
    void writesSarifAndMarkdownForAnInvalidFile() throws IOException {
        sample("isik-patient-invalid.json");
        Path sarif = dir.resolve("report.sarif");
        Path markdown = dir.resolve("summary.md");

        int code = run(dir.toString(), "--sarif", sarif.toString(), "--markdown", markdown.toString());

        assertThat(code).isEqualTo(Cli.INVALID);
        var doc = JsonMapper.builder().build().readTree(Files.readString(sarif));
        var errors = doc.path("runs").get(0).path("results");
        assertThat(errors).isNotEmpty();
        assertThat(errors.get(0).path("locations").get(0).path("physicalLocation").path("artifactLocation")
                .path("uri").asString()).endsWith("isik-patient-invalid.json");
        assertThat(Files.readString(markdown)).contains("| 1 | 0 | 1 | 3 |")
                .contains("`Patient`: Patient.identifier: minimum required = 1");
    }

    @Test
    void aFileThatIsNotFhirFailsInsteadOfCrashing() throws IOException {
        Files.writeString(dir.resolve("broken.json"), "{ not json");

        int code = run(dir.toString());

        assertThat(code).isEqualTo(Cli.INVALID);
        assertThat(out.toString(StandardCharsets.UTF_8)).contains("FAIL").contains("Not valid JSON");
    }

    @Test
    void unusableArgumentsGiveUsageAndExitCodeTwo() {
        assertThat(run()).isEqualTo(Cli.USAGE);
        assertThat(run(dir.resolve("missing").toString())).isEqualTo(Cli.USAGE);
        assertThat(run("--profile")).isEqualTo(Cli.USAGE);
        assertThat(err.toString(StandardCharsets.UTF_8)).contains("usage: validate");
    }
}
