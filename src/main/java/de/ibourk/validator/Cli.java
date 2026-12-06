package de.ibourk.validator;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * {@code java -jar validator.jar validate <file-or-folder>... [--profile <canonical>]... [--junit <report.xml>]
 * [--sarif <report.sarif>] [--markdown <summary.md>]}
 *
 * <p>Validates every {@code .json} file (folders are searched recursively) and exits with 0 when all are valid,
 * 1 when at least one has an error, and 2 when the arguments are unusable. Meant for CI pipelines.
 */
public final class Cli {

    static final int OK = 0;
    static final int INVALID = 1;
    static final int USAGE = 2;

    private static final String USAGE_TEXT =
            "usage: validate <file-or-folder>... [--profile <canonical-url>]... [--junit <report.xml>] "
                    + "[--sarif <report.sarif>] [--markdown <summary.md>] [--tx-server <url>]";

    /** One file's outcome: a report, or the reason the file could not be validated at all. */
    record Outcome(Path file, Report report, String problem) {
        boolean failed() {
            return report == null || !report.valid();
        }
    }

    private Cli() {
    }

    public static int run(String[] args, PrintStream out, PrintStream err) {
        return run(args, out, err, null);
    }

    /** @param provided a validator to reuse (tests), or null to load the packages */
    static int run(String[] args, PrintStream out, PrintStream err, ProfileValidator provided) {
        List<Path> inputs = new ArrayList<>();
        List<String> profiles = new ArrayList<>();
        Path junit = null;
        Path sarif = null;
        Path markdown = null;
        String txServer = System.getenv("VALIDATOR_TX_SERVER");
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--tx-server" -> {
                    if (++i == args.length) {
                        return usage(err, "--tx-server needs a value");
                    }
                    txServer = args[i];
                }
                case "--profile" -> {
                    if (++i == args.length) {
                        return usage(err, "--profile needs a value");
                    }
                    profiles.add(args[i]);
                }
                case "--junit" -> {
                    if (++i == args.length) {
                        return usage(err, "--junit needs a file name");
                    }
                    junit = Path.of(args[i]);
                }
                case "--sarif" -> {
                    if (++i == args.length) {
                        return usage(err, "--sarif needs a file name");
                    }
                    sarif = Path.of(args[i]);
                }
                case "--markdown" -> {
                    if (++i == args.length) {
                        return usage(err, "--markdown needs a file name");
                    }
                    markdown = Path.of(args[i]);
                }
                default -> inputs.add(Path.of(args[i]));
            }
        }
        List<Path> files;
        try {
            files = collect(inputs);
        } catch (IOException | IllegalArgumentException e) {
            return usage(err, e.getMessage());
        }
        if (files.isEmpty()) {
            return usage(err, "no .json files given");
        }

        ProfileValidator validator;
        try {
            validator = provided != null ? provided : new ProfileValidator(txServer);
        } catch (IOException e) {
            err.println("cannot load the profile packages: " + e.getMessage());
            return USAGE;
        }
        List<Outcome> outcomes = files.stream().map(f -> validate(validator, f, profiles)).toList();
        outcomes.forEach(o -> print(o, out));
        long failed = outcomes.stream().filter(Outcome::failed).count();
        out.printf("%d file(s), %d valid, %d invalid%n", outcomes.size(), outcomes.size() - failed, failed);

        if (junit != null && !write(junit, JunitXml.of(outcomes), err)
                || sarif != null && !write(sarif, SarifJson.of(outcomes), err)
                || markdown != null && !write(markdown, MarkdownSummary.of(outcomes), err)) {
            return USAGE;
        }
        return failed == 0 ? OK : INVALID;
    }

    private static boolean write(Path file, String content, PrintStream err) {
        try {
            Files.writeString(file, content, StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            err.println("cannot write " + file + ": " + e.getMessage());
            return false;
        }
    }

    private static int usage(PrintStream err, String problem) {
        err.println(problem);
        err.println(USAGE_TEXT);
        return USAGE;
    }

    private static List<Path> collect(List<Path> inputs) throws IOException {
        var files = new ArrayList<Path>();
        for (Path input : inputs) {
            if (Files.isDirectory(input)) {
                try (Stream<Path> walk = Files.walk(input)) {
                    walk.filter(p -> Files.isRegularFile(p) && p.toString().endsWith(".json")).sorted()
                            .forEach(files::add);
                }
            } else if (Files.isRegularFile(input)) {
                files.add(input);
            } else {
                throw new IllegalArgumentException("not a file or folder: " + input);
            }
        }
        return files;
    }

    private static Outcome validate(ProfileValidator validator, Path file, List<String> profiles) {
        try {
            return new Outcome(file, validator.validate(Files.readString(file, StandardCharsets.UTF_8), profiles), null);
        } catch (InvalidInputException | TerminologyServerException | IOException e) {
            return new Outcome(file, null, e.getMessage());
        }
    }

    private static void print(Outcome o, PrintStream out) {
        if (o.report() == null) {
            out.println("FAIL " + o.file() + ": " + o.problem());
            return;
        }
        Report r = o.report();
        out.printf("%s %s (%d errors, %d warnings)%n", r.valid() ? "PASS" : "FAIL", o.file(),
                r.counts().getOrDefault("error", 0L) + r.counts().getOrDefault("fatal", 0L),
                r.counts().getOrDefault("warning", 0L));
        r.issues().stream()
                .filter(i -> i.severity().equals("error") || i.severity().equals("fatal"))
                .forEach(i -> out.println("  " + i.path() + ": " + i.message()));
    }
}
