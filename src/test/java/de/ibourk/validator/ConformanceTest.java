package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.hl7.fhir.utilities.npm.NpmPackage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * Every example resource that the ISiK, MII and Swiss (CH IPS, CH EMR) packages publish for one of their own
 * profiles must validate
 * without errors. This is the check that the packages are loaded completely and correctly.
 */
class ConformanceTest {

    /**
     * Slice "Loinc" of this profile is chosen by a binding to a LOINC value set. Without LOINC the validator cannot
     * tell the slices apart, so the examples cannot pass here.
     */
    private static final Set<String> NEEDS_LOINC_TO_SLICE = Set.of(
            "Observation-ExampleOrganPupilLightReactionLeftPrompt20200311.json",
            "Observation-ExampleOrganPupilLightReactionLeftVerzogert20200311.json",
            "Observation-ExampleOrganPupilLightReactionRightKeine20200311.json");

    /**
     * The Swiss EMR medication examples write Quantity.system as "http://snomed.info/sct|<edition>". With that value
     * the closed dosage slices (conformsTo ch-emed-dosage) do not match; with the plain system URL they do. Checked
     * by hand on MedicationStatement-UC1-MedicationStatement-BelocZok.json. Skipped, not hidden: the validator is
     * right that the slice does not match.
     */
    private static final String SYSTEM_WITH_EDITION = "\"http://snomed.info/sct|";

    /**
     * CH eTOC 3.0.1 Questionnaires reference SDC 5.3.0-ballot extension profiles not shipped in hl7.fhir.uv.extensions.r4
     * 5.3.0 and violate sdc-2; the standalone Composition example cannot resolve its required entry slices without the
     * Bundle. Covered instead by ProfileValidatorTest on a minimal CH eTOC Document Bundle.
     */
    private static final Set<String> KNOWN_ETOC_EXAMPLE_GAPS = Set.of(
            "Bundle-DocumentEtoc.json",
            "Composition-CompositionEtoc.json",
            "Questionnaire-QuestionnaireEtoc.json",
            "Questionnaire-QuestionnaireEtoc-modular.json");

    /** A standalone example points at resources that live in other example files, so a Bundle-only rule fires. */
    private static final String UNRESOLVED_REFERENCE = "Bundled or contained reference not found";

    private static final int MIN_EXAMPLES_CHECKED = 280;

    private static ProfileValidator validator;

    @BeforeAll
    static void load() throws IOException {
        validator = SharedValidator.get();
    }

    record Example(String source, String name, String json) {
    }

    private static List<Example> examples() throws IOException {
        var all = new ArrayList<Example>();
        for (var pkg : FhirPackages.PROFILE_PACKAGES) {
            try (InputStream in = ConformanceTest.class.getClassLoader().getResourceAsStream(pkg.resource())) {
                var npm = NpmPackage.fromPackage(in);
                for (var folder : npm.getFolders().entrySet()) {
                    if (!folder.getKey().startsWith("example")) {
                        continue;
                    }
                    for (String name : folder.getValue().listFiles()) {
                        if (name.endsWith(".json")) {
                            String json = new String(folder.getValue().fetchFile(name), StandardCharsets.UTF_8);
                            all.add(new Example(pkg.name(), name, json));
                        }
                    }
                }
            }
        }
        return all;
    }

    @TestFactory
    Stream<DynamicTest> examplesOfThePackagesAreValid() throws IOException {
        return examples().stream().map(e -> DynamicTest.dynamicTest(e.source() + " / " + e.name(), () -> {
            assumeFalse(NEEDS_LOINC_TO_SLICE.contains(e.name()), "needs LOINC to choose a slice");
            assumeFalse(KNOWN_ETOC_EXAMPLE_GAPS.contains(e.name()), "CH eTOC example relies on unavailable SDC ballot extensions or bundled slice targets");
            assumeFalse(e.json().contains(SYSTEM_WITH_EDITION), "quantity system with edition suffix");
            Report report = validator.validate(e.json(), List.of());
            assumeFalse(report.profiles().isEmpty(), "declares no profile, nothing to conform to");

            boolean standalone = !report.resourceType().equals("Bundle");
            assertThat(report.issues().stream()
                    .filter(i -> i.severity().equals("error"))
                    .filter(i -> !(standalone && i.message().startsWith(UNRESOLVED_REFERENCE))))
                    .as("errors of %s", e.name())
                    .isEmpty();
        }));
    }

    @Test
    void theExampleSetIsComplete() throws IOException {
        // guards against the loader silently finding no examples, which would make the factory above pass vacuously
        assertThat(examples()).hasSizeGreaterThanOrEqualTo(MIN_EXAMPLES_CHECKED);
    }
}
