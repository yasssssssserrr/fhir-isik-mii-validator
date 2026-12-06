package de.ibourk.validator;

import java.util.List;

/** Renders CLI outcomes as Markdown for {@code $GITHUB_STEP_SUMMARY} or a pull request comment. */
final class MarkdownSummary {

    /** GitHub caps a step summary at 1 MiB, so a file with very many errors lists only the first ones. */
    private static final int MAX_ERRORS_PER_FILE = 50;

    private MarkdownSummary() {
    }

    static String of(List<Cli.Outcome> outcomes) {
        long failed = outcomes.stream().filter(Cli.Outcome::failed).count();
        long errors = outcomes.stream().mapToLong(o -> o.report() == null ? 1 : errorsOf(o.report()).size()).sum();
        long warnings = outcomes.stream()
                .filter(o -> o.report() != null)
                .mapToLong(o -> o.report().counts().getOrDefault("warning", 0L)).sum();

        var md = new StringBuilder("## FHIR validation\n\n");
        md.append("| Files | Valid | Invalid | Errors | Warnings |\n|---:|---:|---:|---:|---:|\n");
        md.append("| %d | %d | %d | %d | %d |%n".formatted(outcomes.size(), outcomes.size() - failed, failed, errors,
                warnings));
        if (failed == 0) {
            return md.append("\nAll files are valid.\n").toString();
        }
        for (Cli.Outcome o : outcomes) {
            if (o.failed()) {
                appendFailure(md, o);
            }
        }
        return md.toString();
    }

    private static void appendFailure(StringBuilder md, Cli.Outcome o) {
        List<Report.Issue> errors = o.report() == null ? List.of() : errorsOf(o.report());
        String count = o.report() == null ? "could not be validated" : errors.size() + " error(s)";
        md.append("\n<details><summary>").append(escape(o.file().toString().replace('\\', '/'))).append(" - ")
                .append(count).append("</summary>\n\n");
        if (o.report() == null) {
            md.append("- ").append(escape(o.problem())).append('\n');
        }
        errors.stream().limit(MAX_ERRORS_PER_FILE).forEach(i -> md.append("- `").append(escape(i.path()))
                .append("`: ").append(escape(i.message())).append('\n'));
        if (errors.size() > MAX_ERRORS_PER_FILE) {
            md.append("- ... and ").append(errors.size() - MAX_ERRORS_PER_FILE).append(" more\n");
        }
        md.append("\n</details>\n");
    }

    private static List<Report.Issue> errorsOf(Report report) {
        return report.issues().stream()
                .filter(i -> i.severity().equals("error") || i.severity().equals("fatal"))
                .toList();
    }

    /** Messages quote the validated resource, so they must not be able to inject HTML into the summary. */
    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replaceAll("\\s+", " ");
    }
}
