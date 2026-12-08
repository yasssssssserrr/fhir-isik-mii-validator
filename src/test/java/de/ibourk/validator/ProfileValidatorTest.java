package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ProfileValidatorTest {

    private static final String ISIK_PATIENT = "https://gematik.de/fhir/isik/StructureDefinition/ISiKPatient";

    private static ProfileValidator validator;

    @BeforeAll
    static void load() throws IOException {
        validator = SharedValidator.get();
    }

    static String sample(String name) throws IOException {
        try (InputStream in = ProfileValidatorTest.class.getResourceAsStream("/static/samples/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void validIsikPatientHasNoErrors() throws IOException {
        Report report = validator.validate(sample("isik-patient-valid.json"), List.of());

        assertThat(report.valid()).isTrue();
        assertThat(report.counts()).doesNotContainKeys("error", "fatal");
        assertThat(report.profiles()).containsExactly(ISIK_PATIENT);
    }

    @Test
    void isikPatientWithoutIdentifierFailsOnTheMissingSlice() throws IOException {
        Report report = validator.validate(sample("isik-patient-invalid.json"), List.of());

        assertThat(report.valid()).isFalse();
        assertThat(report.issues()).anySatisfy(i -> {
            assertThat(i.severity()).isEqualTo("error");
            assertThat(i.message()).contains("Patient.identifier: minimum required = 1");
            assertThat(i.profile()).startsWith(ISIK_PATIENT);
        });
    }

    @Test
    void validMiiPatientHasNoErrors() throws IOException {
        assertThat(validator.validate(sample("mii-patient-valid.json"), List.of()).valid()).isTrue();
    }

    @Test
    void miiPatientWithUnknownGenderCodeFailsOnTheCodeBinding() throws IOException {
        Report report = validator.validate(sample("mii-patient-invalid.json"), List.of());

        assertThat(report.valid()).isFalse();
        assertThat(report.issues()).anySatisfy(i -> {
            assertThat(i.severity()).isEqualTo("error");
            assertThat(i.path()).isEqualTo("Patient.gender");
        });
    }

    @Test
    void validMiiLabObservationHasNoErrors() throws IOException {
        assertThat(validator.validate(sample("mii-lab-valid.json"), List.of()).valid()).isTrue();
    }

    @Test
    void miiLabObservationWithoutIdentifierAndCategoryFails() throws IOException {
        Report report = validator.validate(sample("mii-lab-invalid.json"), List.of());

        assertThat(report.valid()).isFalse();
        assertThat(report.issues().stream().filter(i -> i.severity().equals("error")).map(Report.Issue::message))
                .anyMatch(m -> m.contains("Observation.identifier: minimum required = 1"))
                .anyMatch(m -> m.contains("Observation.category: minimum required = 1"));
    }

    @Test
    void explicitProfileOverridesTheDeclaredOne() throws IOException {
        // the MII sample declares the MII profile; the issues must come from the ISiK profile we asked for
        Report report = validator.validate(sample("mii-patient-invalid.json"), List.of(ISIK_PATIENT));

        assertThat(report.profiles()).containsExactly(ISIK_PATIENT);
        assertThat(report.valid()).isFalse();
        assertThat(report.issues()).anySatisfy(i -> assertThat(i.path()).isEqualTo("Patient.gender"));
    }

    @Test
    void unknownProfileIsRejected() {
        assertThatThrownBy(
                        () -> validator.validate("{\"resourceType\":\"Patient\"}", List.of("https://example.org/nope")))
                .isInstanceOf(InvalidInputException.class)
                .hasMessageContaining("Unknown profile");
    }

    @Test
    void inputWithoutResourceTypeIsRejected() {
        assertThatThrownBy(() -> validator.validate("{\"id\":\"x\"}", List.of()))
                .isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> validator.validate("not json", List.of()))
                .isInstanceOf(InvalidInputException.class);
    }

    @Test
    void bundleWithValidEntriesIsValidAndListsEachEntry() throws IOException {
        Report report = validator.validate(sample("bundle-valid.json"), List.of());

        assertThat(report.valid()).isTrue();
        assertThat(report.entries()).hasSize(2).allSatisfy(e -> assertThat(e.valid()).isTrue());
        assertThat(report.entries().get(0).profiles()).containsExactly(ISIK_PATIENT);
    }

    @Test
    void bundleReportsWhichEntryFailed() throws IOException {
        Report report = validator.validate(sample("bundle-mixed.json"), List.of());

        assertThat(report.valid()).isFalse();
        assertThat(report.entries()).extracting(Report.Entry::valid).containsExactly(true, false, true);
        assertThat(report.entries().get(1).resourceId()).isEqualTo("isik-patient-invalid");
        assertThat(report.issues().stream().filter(i -> i.severity().equals("error")))
                .isNotEmpty()
                .allSatisfy(i -> assertThat(i.entry()).isEqualTo(1));
    }

    @Test
    void swissIpsDocumentBundleIsValidAndListsEveryEntry() throws IOException {
        Report report = validator.validate(sample("ch-ips-bundle-valid.json"), List.of());

        assertThat(report.valid()).isTrue();
        assertThat(report.profiles()).containsExactly("http://fhir.ch/ig/ch-ips/StructureDefinition/ch-ips-document");
        assertThat(report.entries()).hasSize(11).allSatisfy(e -> assertThat(e.valid()).isTrue());
    }

    @Test
    void swissIpsDocumentBundleNamesTheEntryThatFails() throws IOException {
        Report report = validator.validate(sample("ch-ips-bundle-invalid.json"), List.of());

        assertThat(report.valid()).isFalse();
        assertThat(report.entries().stream().filter(e -> !e.valid()).map(Report.Entry::index)).containsExactly(10);
        assertThat(report.entries().get(10).resourceType()).isEqualTo("Procedure");
        assertThat(report.issues()).anySatisfy(i -> {
            assertThat(i.severity()).isEqualTo("error");
            assertThat(i.entry()).isEqualTo(10);
            assertThat(i.message()).contains("Procedure.status: minimum required = 1");
        });
    }

    @Test
    void aSingleResourceHasNoEntries() throws IOException {
        assertThat(validator.validate(sample("isik-patient-valid.json"), List.of()).entries()).isEmpty();
    }

    @Test
    void entryOfReadsTheIndexFromABundleLocation() {
        assertThat(ProfileValidator.entryOf("Bundle.entry[3].resource/*Patient/x*/.name[0]")).isEqualTo(3);
        assertThat(ProfileValidator.entryOf("Bundle.type")).isNull();
        assertThat(ProfileValidator.entryOf(null)).isNull();
    }

    private static String condition(String code) {
        return "{\"resourceType\":\"Condition\",\"id\":\"c\",\"code\":{\"coding\":[{\"system\":"
                + "\"http://fhir.de/CodeSystem/bfarm/icd-10-gm\",\"code\":\"" + code + "\"}]}}";
    }

    @Test
    void malformedIcd10GmCodeIsAnErrorAtItsPath() {
        Report report = validator.validate(condition("E119"), List.of());

        assertThat(report.valid()).isFalse();
        assertThat(report.issues()).anySatisfy(i -> {
            assertThat(i.severity()).isEqualTo("error");
            assertThat(i.path()).isEqualTo("Condition.code.coding[0]");
            assertThat(i.message()).contains("'E119'").contains("not whether the code exists");
        });
    }

    private static String coded(String resourceType, String system, String code) {
        return "{\"resourceType\":\"" + resourceType + "\",\"id\":\"x\",\"code\":{\"coding\":[{\"system\":\""
                + system + "\",\"code\":\"" + code + "\"}]}}";
    }

    @Test
    void aWrongLoincCheckDigitIsAnErrorAtTheCoding() {
        Report report = validator.validate(coded("Observation", "http://loinc.org", "2339-1"), List.of());

        assertThat(report.issues()).anySatisfy(i -> {
            assertThat(i.severity()).isEqualTo("error");
            assertThat(i.path()).isEqualTo("Observation.code.coding[0]");
            assertThat(i.message()).contains("expected 2339-0");
        });
        assertThat(validator.validate(coded("Observation", "http://loinc.org", "2339-0"), List.of()).issues())
                .noneMatch(i -> i.message().contains("check digit"));
    }

    @Test
    void aMalformedOpsCodeIsAnErrorAtTheCoding() {
        Report report = validator.validate(coded("Procedure", CodeSyntax.OPS, "5470.11"), List.of());

        assertThat(report.issues()).anySatisfy(i -> {
            assertThat(i.severity()).isEqualTo("error");
            assertThat(i.path()).isEqualTo("Procedure.code.coding[0]");
            assertThat(i.message()).contains("OPS code '5470.11'");
        });
    }

    @Test
    void wellFormedIcd10GmCodesPassTheSyntaxCheck() {
        for (String code : List.of("E11.9", "I10", "A00.0", "M54.16", "G30.1†", "F00.1*")) {
            assertThat(validator.validate(condition(code), List.of()).issues())
                    .as(code).noneMatch(i -> i.message().contains("ICD-10-GM code"));
        }
    }

    @Test
    void profileOfReadsTheCanonicalFromAValidatorMessage() {
        assertThat(ProfileValidator.profileOf("minimum required = 1 (from https://x.example/P|1.0)"))
                .isEqualTo("https://x.example/P|1.0");
        assertThat(ProfileValidator.profileOf("no profile here")).isNull();
    }

    @Test
    void validChEtocDocumentBundleHasNoErrors() throws IOException {
        Report report = validator.validate(sample("ch-etoc-bundle-valid.json"), List.of());

        assertThat(report.valid())
                .withFailMessage(() -> "Expected valid CH eTOC bundle, got issues: " + report.issues())
                .isTrue();
    }

    @Test
    void chEtocReferralWithoutPlacerIdentifierFailsValidation() throws IOException {
        String broken = sample("ch-etoc-bundle-valid.json").replaceFirst(
                "\"identifier\": \\[[\\s\\S]*?\"value\": \"REF-2026-001\"\\s*\\}\\s*\\],", "");
        Report report = validator.validate(broken, List.of());

        assertThat(report.valid()).isFalse();
        assertThat(report.issues()).anySatisfy(i -> {
            assertThat(i.severity()).isEqualTo("error");
            assertThat(i.message()).contains("ServiceRequest.identifier");
        });
    }
}
