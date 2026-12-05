package de.ibourk.validator;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.support.DefaultProfileValidationSupport;
import ca.uhn.fhir.context.support.IValidationSupport;
import ca.uhn.fhir.validation.FhirValidator;
import ca.uhn.fhir.validation.SingleValidationMessage;
import ca.uhn.fhir.validation.ValidationOptions;
import ca.uhn.fhir.validation.ValidationResult;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.hl7.fhir.common.hapi.validation.support.CachingValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.CommonCodeSystemsTerminologyService;
import org.hl7.fhir.common.hapi.validation.support.InMemoryTerminologyServerValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.NpmPackageValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.PrePopulatedValidationSupport;
import org.hl7.fhir.r4.model.StructureDefinition;
import org.hl7.fhir.utilities.npm.NpmPackage;
import org.hl7.fhir.common.hapi.validation.support.SnapshotGeneratingValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.ValidationSupportChain;
import org.hl7.fhir.common.hapi.validation.validator.FhirInstanceValidator;
import org.springframework.stereotype.Service;

/** Validates FHIR R4 JSON against the ISiK and MII profiles with the HAPI FHIR instance validator. */
@Service
public class ProfileValidator {

    private static final Pattern FROM_PROFILE = Pattern.compile("\\(from (https?://[^)\\s]+)\\)");

    /**
     * Errors that only say a code system is not available here (LOINC, SNOMED CT and the like are not bundled),
     * which tells nothing about the resource. They are reported as warnings so that valid resources stay valid.
     */
    private static final Pattern TERMINOLOGY_NOT_CHECKED = Pattern.compile(
            "CodeSystem is unknown and can't be validated|Unknown Code System|CodeSystem could not be found"
                    + "|Unable to expand ValueSet|so the code cannot be validated"
                    + "|http://snomed\\.info/sct|http://loinc\\.org|standardterms\\.edqm\\.eu"
                    + "|urn:iso:std:iso:11073|ihe\\.formatcode|bfarm/(icd-10-gm|ops)");

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final FhirContext context = FhirContext.forR4Cached();
    private final IValidationSupport support;
    private final FhirValidator validator;

    public ProfileValidator() throws IOException {
        var npm = new NpmPackageValidationSupport(context);
        for (var pkg : FhirPackages.DEPENDENCIES) {
            npm.loadPackageFromClasspath(pkg.resource());
        }
        for (var pkg : FhirPackages.PROFILE_PACKAGES) {
            npm.loadPackageFromClasspath(pkg.resource());
        }
        support = new CachingValidationSupport(new ValidationSupportChain(
                npm,
                extensionDefinitionsOf(FhirPackages.XVER),
                new DefaultProfileValidationSupport(context),
                new CommonCodeSystemsTerminologyService(context),
                new InMemoryTerminologyServerValidationSupport(context),
                new SnapshotGeneratingValidationSupport(context)));
        validator = context.newValidator().registerValidatorModule(new FhirInstanceValidator(support));
    }

    /**
     * Only the StructureDefinitions of a package. The cross-version package also ships R5 ValueSets and CodeSystems
     * under the R4 canonical URLs, which would override the R4 ones (MedicationStatement.status "active" would
     * stop validating), so its terminology must not be loaded.
     */
    private PrePopulatedValidationSupport extensionDefinitionsOf(FhirPackages.Pkg pkg) throws IOException {
        var support = new PrePopulatedValidationSupport(context);
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(pkg.resource())) {
            var folder = NpmPackage.fromPackage(in).getFolders().get("package");
            for (String name : folder.listFiles()) {
                if (name.startsWith("StructureDefinition-") && name.endsWith(".json")) {
                    String json = new String(folder.fetchFile(name), StandardCharsets.UTF_8);
                    support.addStructureDefinition(context.newJsonParser().parseResource(StructureDefinition.class, json));
                }
            }
        }
        return support;
    }

    /** True when a StructureDefinition with this canonical URL is loaded. */
    public boolean knowsProfile(String canonical) {
        return support.fetchStructureDefinition(canonical) != null;
    }

    /**
     * Validates the raw JSON, so a wrong code or a misspelled element is reported as an issue instead of being
     * rejected by the parser.
     *
     * @param json     a FHIR R4 resource as JSON
     * @param profiles canonical URLs to validate against; when empty, the resource's own {@code meta.profile}
     *                 entries are used
     * @throws InvalidInputException if the input is not a JSON object with a resourceType, or names an unknown profile
     */
    public Report validate(String json, List<String> profiles) {
        JsonNode root = parse(json);
        for (String profile : profiles) {
            if (!knowsProfile(profile)) {
                throw new InvalidInputException("Unknown profile: " + profile);
            }
        }
        var options = new ValidationOptions();
        profiles.forEach(options::addProfile);
        ValidationResult result = validator.validateWithResult(json, options);

        var issues = result.getMessages().stream().map(ProfileValidator::toIssue).toList();
        List<String> applied = profiles;
        if (applied.isEmpty()) {
            applied = new ArrayList<>();
            for (JsonNode p : root.path("meta").path("profile")) {
                applied.add(p.asString());
            }
        }
        return Report.of(root.path("resourceType").asString(), root.path("id").asString(null), applied, issues);
    }

    private static Report.Issue toIssue(SingleValidationMessage m) {
        String severity = m.getSeverity().getCode();
        String message = m.getMessage();
        if (severity.equals("error") && TERMINOLOGY_NOT_CHECKED.matcher(message).find()) {
            severity = "warning";
            message = "Terminology not checked: " + message;
        }
        return new Report.Issue(severity, m.getLocationString(), m.getLocationLine(), message, profileOf(message));
    }

    private JsonNode parse(String json) {
        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (JacksonException e) {
            throw new InvalidInputException("Not valid JSON: " + e.getOriginalMessage());
        }
        if (root == null || !root.isObject() || !root.path("resourceType").isString()) {
            throw new InvalidInputException("Not a FHIR resource: the JSON object needs a resourceType");
        }
        return root;
    }

    /** The validator names the profile that raised an issue as "(from <canonical>)" at the end of the message. */
    static String profileOf(String message) {
        Matcher m = FROM_PROFILE.matcher(message);
        return m.find() ? m.group(1) : null;
    }

}
