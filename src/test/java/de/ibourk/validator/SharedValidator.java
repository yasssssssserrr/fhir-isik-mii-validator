package de.ibourk.validator;

import java.io.IOException;

/** One validator for all tests that need a plain {@link ProfileValidator}: each one holds every FHIR package in memory. */
final class SharedValidator {

    private static ProfileValidator instance;

    private SharedValidator() {
    }

    static synchronized ProfileValidator get() throws IOException {
        if (instance == null) {
            instance = new ProfileValidator();
        }
        return instance;
    }
}
