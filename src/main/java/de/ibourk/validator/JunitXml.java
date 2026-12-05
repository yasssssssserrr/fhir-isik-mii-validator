package de.ibourk.validator;

import java.util.List;
import java.util.stream.Collectors;

/** Renders CLI outcomes as JUnit XML, one test case per file, so CI systems can show them as test results. */
final class JunitXml {

    private JunitXml() {
    }

    static String of(List<Cli.Outcome> outcomes) {
        long failures = outcomes.stream().filter(Cli.Outcome::failed).count();
        var xml = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<testsuite name=\"fhir-validation\" tests=\"").append(outcomes.size())
                .append("\" failures=\"").append(failures).append("\">\n");
        for (Cli.Outcome o : outcomes) {
            xml.append("  <testcase classname=\"fhir-validation\" name=\"").append(escape(o.file().toString()));
            if (!o.failed()) {
                xml.append("\"/>\n");
                continue;
            }
            xml.append("\">\n    <failure message=\"").append(escape(summary(o))).append("\">")
                    .append(escape(details(o))).append("</failure>\n  </testcase>\n");
        }
        return xml.append("</testsuite>\n").toString();
    }

    private static String summary(Cli.Outcome o) {
        return o.report() == null ? o.problem() : errors(o.report()).size() + " error(s)";
    }

    private static String details(Cli.Outcome o) {
        if (o.report() == null) {
            return o.problem();
        }
        return errors(o.report()).stream().map(i -> i.path() + ": " + i.message()).collect(Collectors.joining("\n"));
    }

    private static List<Report.Issue> errors(Report report) {
        return report.issues().stream()
                .filter(i -> i.severity().equals("error") || i.severity().equals("fatal"))
                .toList();
    }

    private static String escape(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
