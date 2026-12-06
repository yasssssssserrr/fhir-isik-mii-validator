package de.ibourk.validator;

import java.util.regex.Pattern;

/**
 * Offline checks of how a code is written, for the code systems that are not bundled (see docs/ARCHITECTURE.md).
 * They catch typos; they cannot tell whether a well-formed code exists.
 */
final class CodeSyntax {

    static final String ICD_10_GM = "http://fhir.de/CodeSystem/bfarm/icd-10-gm";
    static final String OPS = "http://fhir.de/CodeSystem/bfarm/ops";
    static final String LOINC = "http://loinc.org";

    /** A letter, two digits, optionally a dot and 1 to 4 digits, optionally a dagger/asterisk/exclamation mark. */
    private static final Pattern ICD_10_GM_CODE = Pattern.compile("[A-Z]\\d{2}(\\.\\d{1,4})?[!*+\\u2020]?");

    /** Chapter digit, hyphen, two digits and an optional third character (group or heading), optional dot and 1-2. */
    private static final Pattern OPS_CODE = Pattern.compile("[1-9]-\\d{2}[0-9a-zA-Z]?(\\.[0-9a-zA-Z]{1,2})?");

    private static final Pattern LOINC_WITH_CHECK_DIGIT = Pattern.compile("(\\d{1,7})-(\\d)");
    private static final Pattern DIGITS_ONLY = Pattern.compile("\\d+");

    private CodeSyntax() {
    }

    /** What is wrong with the code, or null when it is fine or its system has no check. */
    static String problemWith(String system, String code) {
        if (system == null) {
            return null;
        }
        return switch (system) {
            case ICD_10_GM -> ICD_10_GM_CODE.matcher(code).matches() ? null
                    : "ICD-10-GM code '" + code + "' is malformed: expected a letter and two digits, then optionally "
                            + "a dot and 1 to 4 digits (for example E11.9). Only the syntax is checked, not whether "
                            + "the code exists.";
            case OPS -> OPS_CODE.matcher(code).matches() ? null
                    : "OPS code '" + code + "' is malformed: expected a chapter digit, a hyphen and two or three "
                            + "characters, then optionally a dot and 1 or 2 characters (for example 5-470.11). Only "
                            + "the syntax is checked, not whether the code exists.";
            case LOINC -> loincProblem(code);
            default -> null;
        };
    }

    /**
     * LOINC codes are digits, a hyphen and a mod-10 (Luhn) check digit, for example 2339-0. Codes with letters
     * (LA..., LP..., LG...) are not checked.
     */
    private static String loincProblem(String code) {
        var m = LOINC_WITH_CHECK_DIGIT.matcher(code);
        if (m.matches()) {
            int expected = checkDigit(m.group(1));
            return expected == Integer.parseInt(m.group(2)) ? null
                    : "LOINC code '" + code + "' has a wrong check digit (expected " + m.group(1) + "-" + expected
                            + "). Only the check digit is verified, not whether the code exists.";
        }
        return DIGITS_ONLY.matcher(code).matches()
                ? "LOINC code '" + code + "' is malformed: it needs a hyphen and a check digit (for example 2339-0)."
                : null;
    }

    /** Luhn check digit of the digits before the hyphen. */
    static int checkDigit(String digits) {
        int sum = 0;
        boolean doubled = true;
        for (int i = digits.length() - 1; i >= 0; i--) {
            int d = digits.charAt(i) - '0';
            if (doubled) {
                d *= 2;
                if (d > 9) {
                    d -= 9;
                }
            }
            sum += d;
            doubled = !doubled;
        }
        return (10 - sum % 10) % 10;
    }
}
