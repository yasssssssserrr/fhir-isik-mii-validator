package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class CodeSyntaxTest {

    @Test
    void realLoincCodesHaveTheirOwnCheckDigit() {
        // glucose, hemoglobin, systolic blood pressure, HbA1c
        for (String code : List.of("2339-0", "718-7", "8480-6", "4548-4")) {
            assertThat(CodeSyntax.problemWith(CodeSyntax.LOINC, code)).as(code).isNull();
        }
    }

    @Test
    void aWrongLoincCheckDigitIsNamedWithTheExpectedOne() {
        assertThat(CodeSyntax.problemWith(CodeSyntax.LOINC, "2339-1"))
                .contains("wrong check digit").contains("expected 2339-0");
    }

    @Test
    void aLoincCodeWithoutHyphenIsMalformed() {
        assertThat(CodeSyntax.problemWith(CodeSyntax.LOINC, "23390")).contains("needs a hyphen");
    }

    @Test
    void loincPartAndAnswerCodesAreLeftAlone() {
        for (String code : List.of("LA6576-8", "LP14559-6", "MTHU000001")) {
            assertThat(CodeSyntax.problemWith(CodeSyntax.LOINC, code)).as(code).isNull();
        }
    }

    @Test
    void opsCodesFromHeadingToFullCodeAreAccepted() {
        for (String code : List.of("5-47", "5-470", "5-470.1", "5-470.11", "5-470.x", "8-98g.10", "1-100")) {
            assertThat(CodeSyntax.problemWith(CodeSyntax.OPS, code)).as(code).isNull();
        }
    }

    @Test
    void malformedOpsCodesAreReported() {
        for (String code : List.of("5470.11", "0-470", "5-4", "5-470.111", "5-470.", "X-470")) {
            assertThat(CodeSyntax.problemWith(CodeSyntax.OPS, code)).as(code).contains("OPS code");
        }
    }

    @Test
    void otherSystemsAndMissingSystemsAreNotChecked() {
        assertThat(CodeSyntax.problemWith("http://snomed.info/sct", "not a code")).isNull();
        assertThat(CodeSyntax.problemWith(null, "2339")).isNull();
    }
}
