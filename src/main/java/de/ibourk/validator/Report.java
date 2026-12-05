package de.ibourk.validator;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * The result of validating one resource. {@code valid} is true when there is no error or fatal issue. For a Bundle,
 * {@code entries} has one line per entry, so a reader sees which of them failed.
 */
public record Report(
        String resourceType,
        String resourceId,
        List<String> profiles,
        boolean valid,
        Map<String, Long> counts,
        List<Issue> issues,
        List<Entry> entries) {

    /**
     * One finding. {@code path} is a FHIRPath-style location such as {@code Patient.identifier[0]}; {@code profile}
     * is the profile that raised it, when the validator says so; {@code entry} is the index of the Bundle entry it
     * belongs to, or null.
     */
    public record Issue(String severity, String path, Integer line, String message, String profile, Integer entry) {
    }

    /** One Bundle entry's own verdict, from the issues located inside it. */
    public record Entry(int index, String resourceType, String resourceId, List<String> profiles, boolean valid,
            Map<String, Long> counts) {
    }

    static Report of(String resourceType, String resourceId, List<String> profiles, List<Issue> issues,
            List<Entry> entries) {
        Map<String, Long> counts = countBySeverity(issues);
        return new Report(resourceType, resourceId, profiles, isValid(counts), counts, issues, entries);
    }

    static Map<String, Long> countBySeverity(List<Issue> issues) {
        return new TreeMap<>(issues.stream().collect(Collectors.groupingBy(Issue::severity, Collectors.counting())));
    }

    static boolean isValid(Map<String, Long> counts) {
        return !counts.containsKey("error") && !counts.containsKey("fatal");
    }
}
