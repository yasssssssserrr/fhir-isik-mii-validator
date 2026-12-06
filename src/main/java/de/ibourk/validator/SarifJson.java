package de.ibourk.validator;

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Renders CLI outcomes as SARIF 2.1.0, which GitHub Code Scanning reads to annotate files. Errors and warnings
 * become results; information messages and "terminology not checked" warnings are left out, because they would bury
 * the findings that matter.
 */
final class SarifJson {

    private static final String SCHEMA = "https://json.schemastore.org/sarif-2.1.0.json";
    private static final String UNREADABLE = "fhir/unreadable";
    private static final String BASE_RULE = "fhir/validation";
    private static final JsonMapper MAPPER = JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    private SarifJson() {
    }

    static String of(List<Cli.Outcome> outcomes) {
        var rules = new TreeSet<String>();
        var results = new ArrayList<Map<String, Object>>();
        for (Cli.Outcome o : outcomes) {
            String uri = uriOf(o.file());
            if (o.report() == null) {
                rules.add(UNREADABLE);
                results.add(result(UNREADABLE, "error", o.problem(), uri, null, Map.of()));
                continue;
            }
            for (Report.Issue i : o.report().issues()) {
                String level = levelOf(i);
                if (level == null) {
                    continue;
                }
                String rule = ruleOf(i);
                rules.add(rule);
                var properties = new LinkedHashMap<String, Object>();
                properties.put("fhirPath", i.path());
                if (i.profile() != null) {
                    properties.put("profile", i.profile());
                }
                results.add(result(rule, level, i.message(), uri, i.line(), properties));
            }
        }
        var driver = new LinkedHashMap<String, Object>();
        driver.put("name", "fhir-isik-mii-validator");
        driver.put("informationUri", "https://github.com/yasssssssserrr/fhir-isik-mii-validator");
        driver.put("rules", rules.stream().map(id -> Map.of("id", id)).toList());
        var run = Map.of("tool", Map.of("driver", driver), "results", results);
        var sarif = new LinkedHashMap<String, Object>();
        sarif.put("$schema", SCHEMA);
        sarif.put("version", "2.1.0");
        sarif.put("runs", List.of(run));
        return MAPPER.writeValueAsString(sarif) + "\n";
    }

    /** SARIF level for an issue, or null when it is not reported. */
    private static String levelOf(Report.Issue i) {
        return switch (i.severity()) {
            case "error", "fatal" -> "error";
            case "warning" -> i.message().startsWith(ProfileValidator.TERMINOLOGY_NOT_CHECKED_PREFIX) ? null : "warning";
            default -> null;
        };
    }

    /** The profile's short name, so results group by the profile that raised them. */
    private static String ruleOf(Report.Issue i) {
        if (i.profile() == null) {
            return BASE_RULE;
        }
        String name = i.profile().split("\\|")[0];
        return "fhir/" + name.substring(name.lastIndexOf('/') + 1);
    }

    private static Map<String, Object> result(String rule, String level, String message, String uri, Integer line,
            Map<String, Object> properties) {
        var location = new LinkedHashMap<String, Object>();
        location.put("artifactLocation", Map.of("uri", uri));
        if (line != null && line >= 1) {
            location.put("region", Map.of("startLine", line));
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("ruleId", rule);
        result.put("level", level);
        result.put("message", Map.of("text", message));
        result.put("locations", List.of(Map.of("physicalLocation", location)));
        if (!properties.isEmpty()) {
            result.put("properties", properties);
        }
        return result;
    }

    /** A repository-relative URI with forward slashes when the file is below the working folder, else absolute. */
    static String uriOf(Path file) {
        Path absolute = file.toAbsolutePath().normalize();
        Path base = Path.of("").toAbsolutePath();
        if (!absolute.startsWith(base)) {
            return absolute.toUri().toString();
        }
        String relative = base.relativize(absolute).toString().replace('\\', '/');
        try {
            return new URI(null, null, relative, null).toString();
        } catch (URISyntaxException e) {
            return relative;
        }
    }
}
