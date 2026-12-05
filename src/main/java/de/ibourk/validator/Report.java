package de.ibourk.validator;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** The result of validating one resource. {@code valid} is true when there is no error or fatal issue. */
public record Report(
        String resourceType,
        String resourceId,
        List<String> profiles,
        boolean valid,
        Map<String, Long> counts,
        List<Issue> issues) {

    /**
     * One finding. {@code path} is a FHIRPath-style location such as {@code Patient.identifier[0]}; {@code profile}
     * is the profile that raised it, when the validator says so.
     */
    public record Issue(String severity, String path, Integer line, String message, String profile) {
    }

    static Report of(String resourceType, String resourceId, List<String> profiles, List<Issue> issues) {
        Map<String, Long> counts = new TreeMap<>(issues.stream()
                .collect(Collectors.groupingBy(Issue::severity, Collectors.counting())));
        boolean valid = !counts.containsKey("error") && !counts.containsKey("fatal");
        return new Report(resourceType, resourceId, profiles, valid, counts, issues);
    }
}
