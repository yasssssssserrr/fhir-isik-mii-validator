package de.ibourk.validator;

import ca.uhn.fhir.context.FhirContext;
import ca.uhn.fhir.context.support.DefaultProfileValidationSupport;
import ca.uhn.fhir.context.support.IValidationSupport;
import ca.uhn.fhir.validation.FhirValidator;
import ca.uhn.fhir.validation.ValidationOptions;
import ca.uhn.fhir.validation.ValidationResult;
import java.io.IOException;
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
import org.hl7.fhir.common.hapi.validation.support.SnapshotGeneratingValidationSupport;
import org.hl7.fhir.common.hapi.validation.support.ValidationSupportChain;
import org.hl7.fhir.common.hapi.validation.validator.FhirInstanceValidator;
import org.springframework.stereotype.Service;

/** Validates FHIR R4 JSON against the ISiK and MII profiles with the HAPI FHIR instance validator. */
@Service
public class ProfileValidator {

    private static final Pattern FROM_PROFILE = Pattern.compile("\\(from (https?://[^)\\s]+)\\)");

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
                new DefaultProfileValidationSupport(context),
                new CommonCodeSystemsTerminologyService(context),
                new InMemoryTerminologyServerValidationSupport(context),
                new SnapshotGeneratingValidationSupport(context)));
        validator = context.newValidator().registerValidatorModule(new FhirInstanceValidator(support));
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

        var issues = result.getMessages().stream()
                .map(m -> new Report.Issue(
                        m.getSeverity().getCode(), m.getLocationString(), m.getLocationLine(), m.getMessage(),
                        profileOf(m.getMessage())))
                .toList();
        List<String> applied = profiles;
        if (applied.isEmpty()) {
            applied = new ArrayList<>();
            for (JsonNode p : root.path("meta").path("profile")) {
                applied.add(p.asString());
            }
        }
        return Report.of(root.path("resourceType").asString(), root.path("id").asString(null), applied, issues);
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
